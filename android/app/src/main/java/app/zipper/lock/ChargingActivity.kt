

package app.zipper.lock

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen charging animation, shown on its own (no zipper): the chosen charging video fills the
 * screen with the neon battery badge and the real battery %. It opens when the charger is plugged in
 * (even on top of other apps) and when the power button is pressed while charging. Tap to close;
 * it also closes by itself after the chosen time (default 4 s) or when the charger is pulled out.
 */
class ChargingActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_PREVIEW = "preview"
        const val NOTICE_ID = 3

        /** True when the user picked a charging animation (not Off) and its video is in the app. */
        fun enabled(context: Context): Boolean =
            ChargeSettings.video(context, ChargeSettings.choice(context)) != null

        fun intent(context: Context, preview: Boolean = false): Intent =
            Intent(context, ChargingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_PREVIEW, preview)
    }

    private val preview = mutableStateOf(false)
    private val opened = mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) setShowWhenLocked(true)
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goFullScreen()
        try { getSystemService(NotificationManager::class.java)?.cancel(NOTICE_ID) } catch (_: Exception) { }

        val video = ChargeSettings.video(this, ChargeSettings.choice(this))
        if (video == null) { finish(); return }
        setContent { ChargingScreen(video, preview.value, opened.value) { close() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent?) {
        preview.value = intent?.getBooleanExtra(EXTRA_PREVIEW, false) == true
        opened.value = SystemClock.elapsedRealtime() // restart the timer on every new open
    }

    private fun close() {
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    private fun goFullScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    @Composable
    private fun ChargingScreen(video: String, preview: Boolean, opened: Long, onClose: () -> Unit) {
        val battery = rememberBattery()
        var time by remember { mutableStateOf(clock()) }
        LaunchedEffect(Unit) { while (true) { time = clock(); delay(1_000) } }
        // Closes by itself after the time chosen in the picker (default 4 s); tapping closes it sooner.
        // "Until tapped" (0) keeps it on until you tap it or pull out the charger.
        val seconds = remember(opened) { ChargeSettings.seconds(this@ChargingActivity) }
        LaunchedEffect(opened, seconds) {
            if (seconds > 0) {
                // Opened while the screen is off (ready for the next power press): start counting
                // only once the screen is on, so it is still there when the person looks.
                val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                while (!pm.isInteractive) delay(200)
                delay(seconds * 1_000L); onClose()
            }
        }
        // Charger pulled out: nothing to show any more (the preview plays without a charger).
        LaunchedEffect(battery.charging, preview) {
            if (!preview && !battery.charging) { delay(800); onClose() }
        }
        val wide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .clickable(remember { MutableInteractionSource() }, indication = null) { onClose() }
        ) {
            VideoSkinFabric(
                source = video, progress = 0f, pullY = 0f, active = true,
                modifier = Modifier.fillMaxSize(), onFrame = { }, onError = { },
            )
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(time, fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    if (battery.charging) "Charging · ${battery.level}%" else "Preview · ${battery.level}%",
                    fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f),
                )
            }
            ChargingBadge(
                battery.level,
                Modifier.align(Alignment.Center)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(if (wide) 0.5f else 0.9f)
                    .aspectRatio(BADGE_RATIO),
            )
            Text(
                "Tap to close", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp),
            )
        }
    }

    private fun clock(): String =
        SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm", Locale.getDefault()).format(Date())
}

