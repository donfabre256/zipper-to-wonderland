package app.zipper.lock

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** First open only: remembers on this phone that the welcome screen was finished. */
object Welcome {
    private const val PREFS = "welcome"
    private const val KEY_SEEN = "seen"
    fun seen(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SEEN, false)
    fun markSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SEEN, true).apply()
    }
}

private val WBlue = Color(0xFF00D4FF)
private val WRed = Color(0xFFFF2D55)
private val WText = Color(0xFFF0F5FF)
private val WSub = Color(0xFF8CA6CC)

/**
 * Shown the first time the app opens, before the permissions. It stays when the user comes back
 * from the permission screens, then "Start" closes it for good.
 * [permissionsDone] true once the permissions were granted or already asked for.
 */
@Composable
fun WelcomeScreen(permissionsDone: Boolean, onAllow: () -> Unit, onStart: () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF07070F), Color(0xFF0B0B22), Color(0xFF07070F))))
            // Block taps from reaching the zipper underneath.
            .clickable(remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 32.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painterResource(R.mipmap.ic_launcher), contentDescription = null,
                modifier = Modifier.size(112.dp).clip(RoundedCornerShape(28.dp)).border(2.dp, WBlue, RoundedCornerShape(28.dp)),
            )
            Spacer(Modifier.height(28.dp))
            Text("Welcome to", color = WSub, fontSize = 18.sp, textAlign = TextAlign.Center)
            Text(
                "ZIPPER PRO", color = WBlue, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = 4.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text("from Fabre Technologies", color = WText, fontSize = 16.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Text(
                if (permissionsDone) "You're all set. Unzip your screen to unlock."
                else "Zipper Pro needs permission to show the zipper on your screen and send its notification.",
                color = WSub, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(36.dp))
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp))
                    .background(Brush.horizontalGradient(listOf(WBlue, WRed)))
                    .clickable { if (permissionsDone) onStart() else onAllow() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (permissionsDone) "START" else "ALLOW PERMISSIONS",
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                )
            }
        }
    }
}
