package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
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
import com.unity3d.ads.UnityAds
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

/** Unity dashboard > Monetization > Ad Units. */
const val UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
private const val UNITY_BANNER_TAG = "ZipperUnityBanner"
private const val UNITY_BANNER_WIDTH_DP = 320
private const val UNITY_BANNER_HEIGHT_DP = 100

private val bannerMain = Handler(Looper.getMainLooper())
private val unityBannerStatus = mutableStateOf("Unity: waiting for banner request")
val BANNER_DEBUG: Boolean get() = DevOptions.bannerStatus

private class UnityBannerSpot(private val key: String) {
    private var view: BannerView? = null
    var owner: Activity? = null
        private set
    private var busy = false
    private var loadStarted = false
    private var retryDelayMs = INITIAL_RETRY_MS
    private var loadTimeout: Runnable? = null
    private var retryTask: Runnable? = null

    /** 0 = waiting, 1 = loaded, 2 = retrying, 3 = attached and loading. */
    val state = mutableIntStateOf(0)
    val viewVersion = mutableIntStateOf(0)

    fun request(activity: Activity) = bannerMain.post {
        if (activity.isFinishing || activity.isDestroyed) return@post
        if (owner != null && owner !== activity) drop()
        if (view != null && (state.intValue == 1 || state.intValue == 3)) return@post
        if (busy) return@post
        owner = activity
        busy = true
        state.intValue = 0
        unityBannerStatus.value = "Unity: waiting for $UNITY_BANNER_PLACEMENT"
        waitForInit(activity, SystemClock.elapsedRealtime())
    }

    private fun waitForInit(activity: Activity, startedAt: Long) {
        if (owner !== activity || activity.isFinishing || activity.isDestroyed) {
            busy = false
            return
        }
        if (UnityAds.isInitialized) {
            bannerMain.postDelayed({
                if (owner === activity) create(activity) else busy = false
            }, 1_000L)
        } else if (SystemClock.elapsedRealtime() - startedAt >= INIT_WAIT_MS) {
            fail("Unity SDK did not initialize")
        } else {
            unityBannerStatus.value = "Unity: initializing SDK"
            bannerMain.postDelayed({ waitForInit(activity, startedAt) }, 500L)
        }
    }

    private fun create(activity: Activity) {
        try {
            val banner = BannerView(
                activity,
                UNITY_BANNER_PLACEMENT,
                UnityBannerSize(UNITY_BANNER_WIDTH_DP, UNITY_BANNER_HEIGHT_DP),
            )
            banner.setListener(object : BannerView.Listener() {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    bannerMain.post {
                        if (view !== banner) {
                            banner.destroy()
                            return@post
                        }
                        cancelLoadTimeout()
                        busy = false
                        retryDelayMs = INITIAL_RETRY_MS
                        state.intValue = 1
                        unityBannerStatus.value = "Unity: $UNITY_BANNER_PLACEMENT loaded"
                        Log.i(UNITY_BANNER_TAG, "Unity banner $key loaded")
                    }
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    bannerMain.post {
                        if (view !== banner) return@post
                        cancelLoadTimeout()
                        view = null
                        banner.destroy()
                        fail("${errorInfo?.errorCode}: ${errorInfo?.errorMessage}")
                    }
                }
            })
            banner.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (loadStarted || view !== banner) return
                    loadStarted = true
                    v.post {
                        if (view !== banner) return@post
                        loadTimeout = Runnable {
                            if (view === banner && state.intValue == 3) {
                                loadTimeout = null
                                view = null
                                banner.destroy()
                                fail("No response from Unity banner")
                            }
                        }.also { bannerMain.postDelayed(it, LOAD_TIMEOUT_MS) }
                        try {
                            unityBannerStatus.value = "Unity: loading $UNITY_BANNER_PLACEMENT"
                            banner.load()
                        } catch (e: Exception) {
                            cancelLoadTimeout()
                            if (view === banner) view = null
                            banner.destroy()
                            fail(e.message ?: e.javaClass.simpleName)
                        }
                    }
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
            view = banner
            loadStarted = false
            viewVersion.intValue += 1
            state.intValue = 3
        } catch (e: Exception) {
            view = null
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(reason: String) {
        busy = false
        loadStarted = false
        state.intValue = 2
        unityBannerStatus.value = "Unity banner failed: $reason"
        Log.e(UNITY_BANNER_TAG, "$UNITY_BANNER_PLACEMENT ($key) failed: $reason")
        retryTask?.let(bannerMain::removeCallbacks)
        val activity = owner ?: return
        val delay = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
        unityBannerStatus.value += "; retrying in ${delay / 1000}s"
        retryTask = Runnable {
            retryTask = null
            if (owner === activity && !activity.isFinishing && !activity.isDestroyed) request(activity)
        }.also { bannerMain.postDelayed(it, delay) }
    }

    private fun cancelLoadTimeout() {
        loadTimeout?.let(bannerMain::removeCallbacks)
        loadTimeout = null
    }

    fun takeView(): BannerView? {
        val banner = view ?: return null
        (banner.parent as? ViewGroup)?.removeView(banner)
        return banner
    }

    fun drop() {
        cancelLoadTimeout()
        retryTask?.let(bannerMain::removeCallbacks)
        retryTask = null
        try {
            view?.destroy()
        } catch (e: Exception) {
            Log.w(UNITY_BANNER_TAG, "Failed to destroy banner for $key", e)
        }
        view = null
        owner = null
        busy = false
        loadStarted = false
        state.intValue = 0
    }

    private companion object {
        const val INIT_WAIT_MS = 15_000L
        const val LOAD_TIMEOUT_MS = 15_000L
        const val INITIAL_RETRY_MS = 15_000L
        const val MAX_RETRY_MS = 5 * 60_000L
    }
}

private object UnityBanners {
    private val spots = HashMap<String, UnityBannerSpot>()
    fun spot(key: String) = spots.getOrPut(key) { UnityBannerSpot(key) }
    fun release(activity: Activity) = bannerMain.post {
        spots.values.forEach { if (it.owner === activity) it.drop() }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
private fun UnityBannerOrWait(spotKey: String, modifier: Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val spot = remember(spotKey) { UnityBanners.spot(spotKey) }
    DisposableEffect(activity, spotKey) {
        spot.request(activity)
        onDispose {
            if (activity.isFinishing || activity.isDestroyed) UnityBanners.release(activity)
        }
    }

    val state = spot.state.intValue
    val banner = if (state == 1 || state == 3) {
        remember(spot, spot.viewVersion.intValue) { spot.takeView() }
    } else null
    Box(
        modifier.fillMaxWidth().height(UNITY_BANNER_HEIGHT_DP.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1A1A24)),
        contentAlignment = Alignment.Center,
    ) {
        if (banner != null) {
            AndroidView(
                factory = { banner },
                modifier = Modifier.width(UNITY_BANNER_WIDTH_DP.dp).height(UNITY_BANNER_HEIGHT_DP.dp),
            )
        }
    }
}

@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    if (!BANNER_DEBUG) {
        UnityBannerOrWait("top", modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        UnityBannerOrWait("top", Modifier)
        Text(
            unityBannerStatus.value,
            color = Color(0xFF9A9AA8),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun GridBannerAd(spotKey: String, modifier: Modifier = Modifier) {
    UnityBannerOrWait(spotKey, modifier)
}
