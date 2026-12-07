package app.zipper.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {
    private val lockRevision = mutableIntStateOf(0)
    private var openingPhone = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        goFullScreen()

        val serviceIntent = Intent(this, LockScreenService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent) else startService(serviceIntent)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }

        MobileAds.initialize(this) {}
        initUnityAds(this)

        setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    ZipperScreen(resetKey = lockRevision.intValue, onUnlocked = { unlockToPhone() })
                    NativeAdCard(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                    )
                }
            }
        }
    }

    /** Zipper shows ON TOP of the phone lock. It does not remove the lock yet. */
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    /** After unzipping: go straight to PIN/pattern/password (swipe lock is skipped). */
    private fun unlockToPhone() {
        if (openingPhone) return
        openingPhone = true
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked) { goHome(); return }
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
        LockScreenService.releaseUntilNextScreenOff(this)
        moveTaskToBack(true)
    }

    private fun goHome() {
        openingPhone = false
        LockScreenService.releaseUntilNextScreenOff(this)
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // Keep the unlocked zipper activity and its decoded artwork warm for the next screen-on.
        moveTaskToBack(true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openingPhone = false
        lockRevision.intValue += 1
        SkinImageCache.preloadSelected(this)
        showOverLockScreen()
        goFullScreen()
    }

    private fun goFullScreen() {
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

    @Deprecated("Back is an emergency exit to the phone's own lock or home screen")
    override fun onBackPressed() {
        // Safety exit: the phone's own lock (PIN/pattern) still protects the device.
        openingPhone = false
        LockScreenService.releaseUntilNextScreenOff(this)
        moveTaskToBack(true)
    }
}
