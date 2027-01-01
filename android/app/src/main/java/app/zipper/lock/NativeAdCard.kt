package app.zipper.lock

import android.graphics.Color
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.nativead.NativeAdView

const val ADMOB_PRODUCTION_NATIVE_UNIT_ID = "ca-app-pub-1017076635200974/7136822122"
internal const val ADMOB_TEST_NATIVE_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"

/**
 * AdMob native ad rendered with SDK-owned views. The ad comes from [AdCache], which loads ads
 * when the app opens, so it appears immediately. Shows nothing until an ad is ready.
 */
@Composable
fun NativeAdCard(modifier: Modifier = Modifier, slotKey: String? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context) }
    // Each ad slot keeps its own ad, so scrolling away and back doesn't reload it.
    // A named slot (the spots between skins) keeps the same ad even after the grid recycles it.
    val autoSlot = currentCompositeKeyHash
    val slot = slotKey?.hashCode() ?: autoSlot
    val version = AdCache.nativeVersion.intValue
    val current = remember(slot, version) { AdCache.nativeFor(slot) }

    if (current == null) {
        // Debug APKs show why the ad is missing so it can be fixed; release builds show nothing.
        val reason = AdCache.lastNativeError.value
        if (BuildConfig.DEBUG && reason != null) Text(reason, fontSize = 10.sp, color = androidx.compose.ui.graphics.Color.White,
            modifier = modifier.background(androidx.compose.ui.graphics.Color(0x99000000)).padding(4.dp))
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx -> NativeAdView(ctx) },
        update = { view ->
            view.removeAllViews()
            val pad = (8 * ctx(view).resources.displayMetrics.density).toInt()
            val row = LinearLayout(view.context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(pad, pad, pad, pad)
                setBackgroundColor(Color.WHITE)
            }
            // "Ad" attribution badge is required by AdMob native ad policy.
            val badge = TextView(view.context).apply {
                text = "Ad"; textSize = 10f; setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#F4B400")); setPadding(pad / 2, 0, pad / 2, 0)
            }
            row.addView(badge)
            val icon = ImageView(view.context)
            row.addView(icon, LinearLayout.LayoutParams(pad * 5, pad * 5).apply { marginStart = pad })
            current.icon?.drawable?.let { icon.setImageDrawable(it) } ?: run { icon.visibility = View.GONE }
            view.iconView = icon
            val headline = TextView(view.context).apply {
                text = current.headline; textSize = 14f; setTextColor(Color.BLACK); maxLines = 2
            }
            row.addView(headline, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = pad })
            view.headlineView = headline
            val action = Button(view.context).apply { text = current.callToAction; textSize = 12f }
            if (current.callToAction == null) action.visibility = View.GONE
            row.addView(action)
            view.callToActionView = action
            view.addView(row)
            view.setNativeAd(current)
        },
    )
}

private fun ctx(view: View) = view.context
