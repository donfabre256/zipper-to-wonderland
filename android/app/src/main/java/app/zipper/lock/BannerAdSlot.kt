package app.zipper.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * Paste your AdMob BANNER ad unit ID here (AdMob → Apps → Ad units → Add ad unit → Banner).
 * While it is empty, release builds show a small native ad in this slot instead.
 */
const val ADMOB_PRODUCTION_BANNER_UNIT_ID = ""
private const val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

/**
 * Banner that sits in its own space in the Skin Pack (never floats over other content).
 * The space is reserved up front so the skins below don't jump when the ad arrives.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    val unitId = if (ADMOB_TEST_MODE) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_PRODUCTION_BANNER_UNIT_ID
    if (unitId.isBlank()) {
        NativeAdCard(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
        return
    }
    val context = LocalContext.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(320)
        val size = remember(widthDp) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp) }
        var failed by remember { mutableStateOf(false) }
        if (failed) return@BoxWithConstraints
        val adView = remember(unitId, widthDp) {
            AdView(context).apply {
                adUnitId = unitId
                setAdSize(size)
                adListener = object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        android.util.Log.e("ZipperAdMob", "Banner failed: ${error.code} ${error.message}")
                        failed = true
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        }
        DisposableEffect(adView) { onDispose { adView.destroy() } }
        AndroidView(
            factory = { adView },
            modifier = Modifier.fillMaxWidth().height(size.height.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
        )
    }
}
