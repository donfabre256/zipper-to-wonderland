package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.startapp.sdk.ads.banner.BannerFormat
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.ads.banner.BannerRequest

private const val START_IO_BANNER_TAG = "ZipperStartIoBanner"
private val startIoBannerMain = Handler(Looper.getMainLooper())
val BANNER_DEBUG: Boolean get() = DevOptions.bannerStatus

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
private fun StartIoBanner(spotKey: String, activity: Activity, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val initialized by StartIoAds.initialized
    var bannerView by remember(spotKey) { mutableStateOf<View?>(null) }

    DisposableEffect(activity, context, spotKey, initialized) {
        if (!initialized) return@DisposableEffect onDispose {}

        var active = true
        var attempt = 0
        var retryDelayMs = INITIAL_RETRY_MS
        var retryTask: Runnable? = null
        lateinit var requestBanner: () -> Unit

        fun scheduleRetry(reason: String) {
            if (!active) return
            Log.e(START_IO_BANNER_TAG, "Banner $spotKey failed: $reason")
            StartIoAds.bannerStatus.value = "Start.io failed: $reason"
            bannerView = null
            retryTask?.let(startIoBannerMain::removeCallbacks)
            val delay = retryDelayMs
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
            Log.i(START_IO_BANNER_TAG, "Retrying banner $spotKey in ${delay / 1000}s")
            retryTask = Runnable {
                retryTask = null
                requestBanner()
            }.also { startIoBannerMain.postDelayed(it, delay) }
        }

        requestBanner = request@{
            if (!active) return@request
            val currentAttempt = ++attempt
            StartIoAds.bannerStatus.value = "Start.io: requesting standard banner ($spotKey)"
            Log.i(START_IO_BANNER_TAG, "Requesting standard banner for $spotKey")
            try {
                BannerRequest(context)
                    .setAdFormat(BannerFormat.BANNER)
                    .load { creator, error ->
                        startIoBannerMain.post {
                            if (!active || currentAttempt != attempt) return@post
                            if (creator == null) {
                                scheduleRetry(error ?: "No banner returned")
                                return@post
                            }
                            try {
                                val view = creator.create(context, object : BannerListener {
                                    override fun onReceiveAd(banner: View) {
                                        startIoBannerMain.post {
                                            if (active && currentAttempt == attempt) {
                                                bannerView = banner
                                                retryDelayMs = INITIAL_RETRY_MS
                                                StartIoAds.bannerStatus.value = "Start.io: banner loaded"
                                                Log.i(START_IO_BANNER_TAG, "Banner $spotKey loaded")
                                            }
                                        }
                                    }

                                    override fun onFailedToReceiveAd(banner: View) {
                                        startIoBannerMain.post {
                                            if (active && currentAttempt == attempt) {
                                                if (bannerView === banner) bannerView = null
                                                scheduleRetry("SDK banner view failed to load")
                                            }
                                        }
                                    }

                                    override fun onImpression(banner: View) = Unit
                                    override fun onClick(banner: View) = Unit
                                })
                                bannerView = view
                            } catch (e: Exception) {
                                scheduleRetry(e.message ?: e.javaClass.simpleName)
                            }
                        }
                    }
            } catch (e: Exception) {
                scheduleRetry(e.message ?: e.javaClass.simpleName)
            }
        }

        requestBanner()
        onDispose {
            active = false
            retryTask?.let(startIoBannerMain::removeCallbacks)
            bannerView = null
        }
    }

    val view = bannerView
    if (view != null) {
        Box(
            modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(factory = { view }, modifier = Modifier.width(320.dp).height(50.dp))
        }
    }
}

private const val INITIAL_RETRY_MS = 15_000L
private const val MAX_RETRY_MS = 5 * 60_000L

@Composable
private fun StartIoBannerSlot(spotKey: String, modifier: Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    StartIoBanner(spotKey = spotKey, activity = activity, modifier = modifier)
}

@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    if (!BANNER_DEBUG) {
        StartIoBannerSlot("top", modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        StartIoBannerSlot("top", Modifier)
        Text(
            StartIoAds.bannerStatus.value,
            color = Color(0xFF9A9AA8),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun GridBannerAd(spotKey: String, modifier: Modifier = Modifier) {
    StartIoBannerSlot(spotKey, modifier)
}
