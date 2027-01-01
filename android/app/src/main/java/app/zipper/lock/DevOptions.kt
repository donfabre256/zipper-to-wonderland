

package app.zipper.lock

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Hidden developer options (tap the SETTINGS title 5 times in a row).
 * Saved on this phone only, so turning on test ads here never affects other users.
 * Ad networks read the test setting when they start, so the app restarts to apply a change.
 */
object DevOptions {
    private const val PREFS = "dev_options"
    private const val KEY_TEST_ADS = "test_ads"
    private const val KEY_BANNER_STATUS = "banner_status"

    @Volatile var testAds = false
        private set
    @Volatile var bannerStatus = false
        private set
    private var loaded = false

    /** Read once at app start, before any ad network starts. */
    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        testAds = p.getBoolean(KEY_TEST_ADS, false)
        bannerStatus = p.getBoolean(KEY_BANNER_STATUS, false)
        loaded = true
    }

    fun save(context: Context, testAds: Boolean, bannerStatus: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_TEST_ADS, testAds)
            .putBoolean(KEY_BANNER_STATUS, bannerStatus)
            .commit()
    }

    /** Closes the app and opens it again, so Unity and AdMob start with the new setting. */
    fun restart(context: Context) {
        val app = context.applicationContext
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        app.startActivity(launch)
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

/**
 * Counts taps: the "Settings" button counts as the first tap, then keep tapping the SETTINGS title.
 * The 5th tap in a row (each under 2 s apart) opens the menu. From the 2nd tap a message shows how
 * many taps are left, like Android's own "You are 3 steps away from being a developer".
 */
class SecretTapCounter {
    private var count = 0
    private var lastAt = 0L
    private var toast: Toast? = null
    fun tap(context: Context): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        count = if (now - lastAt < 2_000L) count + 1 else 1
        lastAt = now
        toast?.cancel()
        if (count >= TAPS) {
            count = 0
            toast = Toast.makeText(context, "Developer options", Toast.LENGTH_SHORT).also { it.show() }
            return true
        }
        if (count >= 2) {
            val left = TAPS - count
            toast = Toast.makeText(context, "$left more tap${if (left == 1) "" else "s"} for Developer options", Toast.LENGTH_SHORT).also { it.show() }
        }
        return false
    }
    private companion object { const val TAPS = 5 }
}

@Composable
fun DevOptionsDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var testAds by remember { mutableStateOf(DevOptions.testAds) }
    var bannerStatus by remember { mutableStateOf(DevOptions.bannerStatus) }
    val changed = testAds != DevOptions.testAds || bannerStatus != DevOptions.bannerStatus
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Developer options") },
        text = {
            Column {
                DevSwitch("Test ads", if (testAds) "On: Unity and AdMob send test ads (no money)" else "Off: real ads", testAds) { testAds = it }
                DevSwitch("Banner status line", "Grey line under the top banner showing what Unity and AdMob answered", bannerStatus) { bannerStatus = it }
                Text(
                    "Only this phone is affected. The app restarts to apply changes.",
                    fontSize = 12.sp, color = Color.Gray,
                )
            }
        },
        confirmButton = {
            TextButton({
                if (!changed) { onClose(); return@TextButton }
                DevOptions.save(context, testAds, bannerStatus)
                Toast.makeText(context, "Restarting…", Toast.LENGTH_SHORT).show()
                DevOptions.restart(context)
            }) { Text(if (changed) "Save & restart" else "Close") }
        },
        dismissButton = { if (changed) TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
private fun DevSwitch(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(note, fontSize = 12.sp, color = Color.Gray)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked, onChange)
    }
}

