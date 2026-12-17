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
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

const val ADMOB_PRODUCTION_NATIVE_UNIT_ID = "ca-app-pub-1017076635200974/7136822122"
private const val ADMOB_TEST_NATIVE_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"

/** Live AdMob native ad rendered with SDK-owned views. Shows nothing until an ad loads. */
@Composable
fun NativeAdCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val adUnitId = if (ADMOB_TEST_MODE) ADMOB_TEST_NATIVE_UNIT_ID else ADMOB_PRODUCTION_NATIVE_UNIT_ID
    var ad by remember { mutableStateOf<NativeAd?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    // Retry after a no-fill: new AdMob apps often fill slowly at first.
    LaunchedEffect(failure) {
        if (failure != null && attempt < 5) { kotlinx.coroutines.delay(30_000L); attempt += 1 }
    }

    DisposableEffect(attempt) {
        var disposed = false
        AdLoader.Builder(context, adUnitId)
            .forNativeAd { loaded -> if (disposed) loaded.destroy() else { ad?.destroy(); ad = loaded; failure = null } }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    android.util.Log.e("ZipperAdMob", "Native ad failed: ${error.code} ${error.message}")
                    failure = "AdMob ad not loaded (code ${error.code}: ${error.message})"
                }
            })
            .build()
            .loadAd(AdRequest.Builder().build())
        onDispose { disposed = true }
    }
    DisposableEffect(Unit) { onDispose { ad?.destroy(); ad = null } }

    val current = ad
    if (current == null) {
        // Debug APKs show why the ad is missing so it can be fixed; release builds show nothing.
        val reason = failure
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
