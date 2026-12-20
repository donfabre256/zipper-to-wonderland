package app.zipper.lock

import androidx.compose.foundation.background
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

/**
 * Paste your AdMob BANNER ad unit ID here (AdMob → Apps → Ad units → Add ad unit → Banner).
 * While it is empty, release builds show a small native ad in this slot instead.
 */
const val ADMOB_PRODUCTION_BANNER_UNIT_ID = ""
internal const val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

/**
 * Banner that sits in its own space in the Skin Pack (never floats over other content).
 * It is loaded when the app opens (see [AdCache]), so it is already there when the pack opens.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    val unitId = if (ADMOB_TEST_MODE) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_PRODUCTION_BANNER_UNIT_ID
    if (unitId.isBlank()) {
        NativeAdCard(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
        return
    }
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context); AdCache.topUp() }
    val version = AdCache.bannerVersion.intValue
    val view = remember(version) { AdCache.bannerView() } ?: return
    AndroidView(
        factory = { view },
        modifier = modifier.fillMaxWidth().height(AdCache.bannerHeightDp().dp)
            .clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
    )
}
