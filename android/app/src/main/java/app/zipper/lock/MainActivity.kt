

package app.zipper.lock

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    private val lockRevision = mutableIntStateOf(0)
    private val lockMode = mutableStateOf(LockMode.WAKE_TO_ZIPPER)
    private var openingPhone = false
    private var verifiedForCycle = false
    private var authenticationInProgress = false
    private var pendingLegacyAuthentication: ((Boolean) -> Unit)? = null
    private lateinit var auth: CloudAuth
    private lateinit var billing: PlayBilling
    private val showAccount = mutableStateOf(false)
    private val crashReport = mutableStateOf<String?>(null)
    private val showWelcome = mutableStateOf(false)
    private val welcomePermissionsDone = mutableStateOf(false)
    private var welcomeAsked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        crashReport.value = CrashLog.pending(this)
        // Ads start loading first, so they are ready the moment the Skin Pack opens.
        initAdMob(this)
        lockMode.value = LockSettings.mode(this)
        if (intent?.action == LockScreenService.ACTION_LOCK_NOW) LockScreenService.releaseUntilNextScreenOff(this)
        markReadyInTheDark(intent)
        showOverLockScreen()
        applyLockWindowMode()
        goFullScreen()

        // Never let a phone that refuses the background service crash the app on first open.
        try {
            val serviceIntent = Intent(this, LockScreenService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent) else startService(serviceIntent)
        } catch (e: Exception) { android.util.Log.e("ZipperLock", "Lock service did not start", e) }

        // Phone Back button / gesture. Open panels in ZipperScreen handle Back first.
        onBackPressedDispatcher.addCallback(this) { backToPhone() }

        // First open: the welcome screen comes first, and its button asks for the permissions.
        // Never shown on the lock screen, only when the phone is unlocked.
        val locked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        showWelcome.value = !Welcome.seen(this) && !locked
        if (showWelcome.value) {
            welcomePermissionsDone.value = lockPermissionsGranted()
        } else {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
            askForLockPermissions()
        }

        auth = CloudAuth(this)
        billing = PlayBilling(this, auth)
        auth.onSessionChanged = { billing.onSessionChanged() }
        lifecycleScope.launch {
            auth.restoreSession()
            billing.start()
            handleAuthIntent(intent)
        }

        setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    ZipperScreen(
                        resetKey = lockRevision.intValue,
                        mode = lockMode.value,
                        onUnlocked = { unlockToPhone() },
                        onAuthenticate = { result -> authenticateBeforeUnzip(result) },
                        premium = billing.active.value,
                        onOpenAccount = { openAccountSecurely() },
                        onModeChange = { mode ->
                            LockSettings.setMode(this@MainActivity, mode)
                            lockMode.value = mode
                            verifiedForCycle = false
                            showOverLockScreen()
                            applyLockWindowMode()
                        },
                    )
                    // Ads live only inside the Skin Pack (banner at the top, native ads between skin rows).
                    if (showWelcome.value) WelcomeScreen(
                        permissionsDone = welcomePermissionsDone.value,
                        onAllow = {
                            welcomeAsked = true
                            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
                            askForLockPermissions()
                            // Phones that open no settings screen (already allowed, or none needed) go straight to Start.
                            welcomePermissionsDone.value = lockPermissionsGranted() || Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                        },
                        onStart = { Welcome.markSeen(this@MainActivity); showWelcome.value = false },
                    )
                    if (showAccount.value) AccountScreen(this@MainActivity, auth, billing) { showAccount.value = false }
                    crashReport.value?.let { report ->
                        AlertDialog(
                            onDismissRequest = { CrashLog.clear(this@MainActivity); crashReport.value = null },
                            title = { Text("Zipper Lock closed unexpectedly") },
                            text = { Text("Send the error report so it can be fixed? It contains only the error and your phone model.") },
                            confirmButton = {
                                TextButton({
                                    CrashLog.clear(this@MainActivity); crashReport.value = null
                                    try { startActivity(CrashLog.emailIntent(report)) } catch (_: Exception) { }
                                }) { Text("Send report") }
                            },
                            dismissButton = {
                                TextButton({ CrashLog.clear(this@MainActivity); crashReport.value = null }) { Text("Not now") }
                            },
                        )
                    }
                }
            }
        }
    }

    /** Zipper shows ON TOP of the phone lock. It does not remove the lock yet. */
    private fun showOverLockScreen() {
        // Only Always-on wakes the display itself. Other modes wait silently behind the dark screen
        // so the zipper is already there when the power button is pressed.
        val wake = lockMode.value == LockMode.ALWAYS_ON
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(wake)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            @Suppress("DEPRECATION")
            if (wake) window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    private fun applyLockWindowMode() {
        if (lockMode.value == LockMode.ALWAYS_ON) {
            // Android cannot draw on a powered-off display; this keeps the black lock screen visible instead.
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** In verify-first mode the first pull attempt asks for the phone's own fingerprint or PIN. */
    private fun authenticateBeforeUnzip(onResult: (Boolean) -> Unit) {
        if (lockMode.value != LockMode.VERIFY_BEFORE_UNZIP || verifiedForCycle) {
            onResult(true)
            return
        }
        if (authenticationInProgress) return
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked || !km.isKeyguardSecure) {
            verifiedForCycle = true
            onResult(true)
            return
        }

        authenticationInProgress = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        authenticationInProgress = false
                        verifiedForCycle = true
                        onResult(true)
                    }

                    override fun onDismissError() {
                        authenticationInProgress = false
                        onResult(false)
                    }

                    override fun onDismissCancelled() {
                        authenticationInProgress = false
                        onResult(false)
                    }
                })
            } catch (_: SecurityException) {
                authenticationInProgress = false
                onResult(false)
            }
        } else {
            val intent = km.createConfirmDeviceCredentialIntent("Unlock zipper", "Confirm your phone lock before unzipping")
            if (intent == null) {
                authenticationInProgress = false
                onResult(false)
                return
            }
            pendingLegacyAuthentication = onResult
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_VERIFY_BEFORE_UNZIP)
            } catch (_: Exception) {
                authenticationInProgress = false
                pendingLegacyAuthentication = null
                onResult(false)
            }
        }
    }

    @Deprecated("Legacy credential confirmation is required on Android 7")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_VERIFY_BEFORE_UNZIP) return
        authenticationInProgress = false
        verifiedForCycle = resultCode == RESULT_OK
        pendingLegacyAuthentication?.invoke(verifiedForCycle)
        pendingLegacyAuthentication = null
    }

    /** After unzipping: go straight to PIN/pattern/password (swipe lock is skipped). */
    private fun unlockToPhone() {
        if (openingPhone) return
        if (lockMode.value == LockMode.VERIFY_BEFORE_UNZIP && verifiedForCycle) {
            goHome()
            return
        }
        openingPhone = true
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked) {
            goHome()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() { goHome() }
                    override fun onDismissError() { exitToPhoneLock() }
                    // Never trap the user: hand over to the phone's own lock screen.
                    override fun onDismissCancelled() { exitToPhoneLock() }
                })
            } catch (_: SecurityException) {
                exitToPhoneLock()
            }
        } else {
            // Android 7 only dismisses an insecure keyguard; a secure one still remains in front.
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
            goHome()
        }
    }

    private fun exitToPhoneLock() {
        openingPhone = false
        verifiedForCycle = false
        LockScreenService.releaseUntilNextScreenOff(this)
        moveTaskToBack(true)
    }

    private fun goHome() {
        openingPhone = false
        verifiedForCycle = false
        LockScreenService.releaseUntilNextScreenOff(this)
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // Keep the unlocked zipper activity and its decoded artwork warm for the next screen-on.
        moveTaskToBack(true)
    }

    /** Google sign-in, email confirmation and password reset links return here as zipperlock://auth. */
    private fun handleAuthIntent(intent: Intent?): Boolean {
        val uri = intent?.data ?: return false
        if (uri.scheme != "zipperlock" || uri.host != "auth") return false
        intent.data = null
        lifecycleScope.launch { auth.handleAuthRedirect(uri); openAccountSecurely() }
        return true
    }

    /**
     * Normal phones: ask for "Display over other apps".
     * Android Go phones (e.g. ZTE Blade A36) have that switched off for good ("Feature not available"),
     * so skip that dead-end screen and make sure full-screen notifications are allowed instead.
     */
    private fun lockPermissionsGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)

    private fun askForLockPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)) return
        val lowRamPhone = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (getSystemService(ActivityManager::class.java)?.isLowRamDevice == true)
        if (!lowRamPhone) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                try { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) } catch (_: Exception) { }
            }
            return
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm != null && !nm.canUseFullScreenIntent()) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                } catch (_: Exception) { }
            }
        }
    }

    /**
     * The zipper was opened while the screen was dark, so it is already waiting when the power button
     * is pressed. Cancel the screen-on backup launch: a second launch at that moment would reset the
     * zipper while the user is already looking at it, which made it seem to "appear" late.
     */
    private fun markReadyInTheDark(intent: Intent?) {
        if (intent?.getBooleanExtra(LockScreenService.EXTRA_SCREEN_OFF, false) == true) {
            LockScreenService.releaseUntilNextScreenOff(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::auth.isInitialized && handleAuthIntent(intent)) return
        // Notification "Lock" button: zip up right now; no relock loop on the next screen-on.
        if (intent.action == LockScreenService.ACTION_LOCK_NOW) LockScreenService.releaseUntilNextScreenOff(this)
        markReadyInTheDark(intent)
        showAccount.value = false
        openingPhone = false
        verifiedForCycle = false
        authenticationInProgress = false
        lockRevision.intValue += 1
        lockMode.value = LockSettings.mode(this)
        SkinImageCache.preloadSelected(this)
        showOverLockScreen()
        applyLockWindowMode()
        goFullScreen()
    }

    /** Account details never appear over the phone's secure keyguard. */
    private fun openAccountSecurely() {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked) { showAccount.value = true; return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() { showAccount.value = true }
                    override fun onDismissError() { exitToPhoneLock() }
                    override fun onDismissCancelled() { exitToPhoneLock() }
                })
            } catch (_: SecurityException) { exitToPhoneLock() }
        } else exitToPhoneLock()
    }

    override fun onResume() {
        super.onResume()
        LockScreenService.clearWakeNotice(this)
        // Back from the permission screens: the welcome screen now says "You're all set".
        if (showWelcome.value) welcomePermissionsDone.value = welcomeAsked || lockPermissionsGranted()
        if ((getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) showAccount.value = false
        if (::billing.isInitialized) {
            lifecycleScope.launch { billing.refreshFromBackend() }
            billing.restorePurchases()
        }
    }

    override fun onDestroy() {
        if (::billing.isInitialized) billing.close()
        super.onDestroy()
    }

    private fun goFullScreen() {
        // Edge to edge on every phone: behind the notch / punch-hole and both system bars.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goFullScreen()
    }

    /** Back with nothing open: safety exit, the phone's own lock (PIN/pattern) still protects the device. */
    private fun backToPhone() {
        openingPhone = false
        verifiedForCycle = false
        LockScreenService.releaseUntilNextScreenOff(this)
        moveTaskToBack(true)
    }

    companion object {
        private const val REQUEST_VERIFY_BEFORE_UNZIP = 7301
    }
}

