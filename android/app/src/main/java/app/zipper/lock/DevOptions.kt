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
 * Developer options are available from Settings and by tapping its title 7 times in a row.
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

/** Counts taps on the SETTINGS title; the 7th tap in a row (under 1.5 s apart) opens the menu. */
class SecretTapCounter {
    private var count = 0
    private var lastAt = 0L
    fun tap(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        count = if (now - lastAt < 1_500L) count + 1 else 1
        lastAt = now
        if (count >= 7) { count = 0; return true }
        return false
    }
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
                DevSwitch("Test ads", if (testAds) "On: ad networks send test ads (no money)" else "Off: real ads", testAds) { testAds = it }
                DevSwitch("Banner status line", "Grey line under the top banner showing the Start.io banner status", bannerStatus) { bannerStatus = it }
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
