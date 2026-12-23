package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.unity3d.ads.UnityAds
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

/** Unity banner placement (Unity dashboard > Monetization > Ad Units). */
const val UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
private const val UNITY_BANNER_TAG = "ZipperUnityBanner"

private val bannerMain = Handler(Looper.getMainLooper())

/**
 * One Unity banner for one ad spot. Every spot (top of the Skin Pack, and each spot between the
 * skins) keeps its own banner, so scrolling or reopening the pack doesn't reload it.
 * Unity is started at app launch (RewardedAds.kt). The banner is only created after Unity has
 * finished starting, is placed on screen in a visible 320x50 box first, and only then loaded
 * (Unity banners can silently fail when they are loaded while not attached to the screen).
 */
private class UnityBannerSpot(val key: String) {
    private var view: BannerView? = null
    var owner: Activity? = null
        private set
    private var busy = false
    private var loadStarted = false
    private var failedAt = 0L
    private var loadTimeout: Runnable? = null
    private var retryTask: Runnable? = null

    /** 0 = waiting for Unity, 3 = on screen and loading, 1 = loaded, 2 = failed. */
    val state = mutableIntStateOf(0)
    /** Goes up each time a new BannerView is made, so the screen picks up the new one. */
    val viewVersion = mutableIntStateOf(0)

    fun request(activity: Activity) = bannerMain.post {
        // A new screen (e.g. after a restart) needs its own banner.
        if (owner != null && owner !== activity) drop()
        if (view != null && (state.intValue == 1 || state.intValue == 3)) return@post
        if (busy) return@post
        if (state.intValue == 2 && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_FAIL_MS) return@post
        state.intValue = 0
        busy = true
        owner = activity
        waitForInit(activity, SystemClock.elapsedRealtime())
    }

    private fun waitForInit(activity: Activity, startedAt: Long) {
        if (owner !== activity) { busy = false; return }
        if (UnityAds.isInitialized) {
            // Small pause after start-up finishes, as Unity recommends, then create the banner.
            bannerMain.postDelayed({ if (owner === activity) create(activity) else busy = false }, 1_000)
            return
        }
        if (SystemClock.elapsedRealtime() - startedAt > INIT_WAIT_MS) {
            fail("Unity not ready after ${INIT_WAIT_MS / 1000}s")
            return
        }
        bannerMain.postDelayed({ waitForInit(activity, startedAt) }, 500)
    }

    private fun create(activity: Activity) {
        try {
            val banner = BannerView(activity, UNITY_BANNER_PLACEMENT, UnityBannerSize(320, 50))
            banner.setListener(object : BannerView.Listener() {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    bannerMain.post {
                        if (view !== banner) {
                            try { banner.destroy() } catch (_: Throwable) {}
                            return@post
                        }
                        cancelLoadTimeout()
                        Log.i(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT ($key) loaded")
                        busy = false
                        state.intValue = 1
                    }
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    bannerMain.post {
                        if (view !== banner) return@post
                        cancelLoadTimeout()
                        view = null
                        try { banner.destroy() } catch (_: Throwable) {}
                        fail("${errorInfo?.errorCode}: ${errorInfo?.errorMessage}")
                    }
                }
            })
            // Load only once the banner is really attached to the visible screen.
            banner.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    if (loadStarted || view !== banner) return
                    loadStarted = true
                    v.post {
                        val timeout = Runnable {
                            if (view === banner && state.intValue == 3) {
                                loadTimeout = null
                                view = null
                                try { banner.destroy() } catch (_: Throwable) {}
                                fail("No load callback after ${LOAD_TIMEOUT_MS / 1000}s")
                            }
                        }
                        loadTimeout = timeout
                        bannerMain.postDelayed(timeout, LOAD_TIMEOUT_MS)
                        try { banner.load() } catch (e: Throwable) {
                            cancelLoadTimeout()
                            if (view === banner) view = null
                            try { banner.destroy() } catch (_: Throwable) {}
                            fail(e.message ?: e.javaClass.simpleName)
                        }
                    }
                }
                override fun onViewDetachedFromWindow(v: android.view.View) {}
            })
            loadStarted = false
            view = banner
            viewVersion.intValue += 1
            state.intValue = 3 // the screen now places it; load() runs once it is attached
        } catch (e: Throwable) {
            view = null
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(reason: String) {
        Log.e(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT ($key) failed: $reason")
        busy = false
        loadStarted = false
        failedAt = SystemClock.elapsedRealtime()
        state.intValue = 2
        retryTask?.let(bannerMain::removeCallbacks)
        val activity = owner ?: return
        retryTask = Runnable {
            retryTask = null
            if (owner === activity && !activity.isFinishing && !activity.isDestroyed) request(activity)
        }.also { bannerMain.postDelayed(it, RETRY_AFTER_FAIL_MS + 100L) }
    }

    private fun cancelLoadTimeout() {
        loadTimeout?.let(bannerMain::removeCallbacks)
        loadTimeout = null
    }

    /** The banner (loading or loaded), taken off any old parent so it can be placed again. */
    fun takeView(): BannerView? {
        val v = view ?: return null
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    fun drop() {
        cancelLoadTimeout()
        retryTask?.let(bannerMain::removeCallbacks)
        retryTask = null
        try { view?.destroy() } catch (_: Throwable) {}
        view = null
        owner = null
        busy = false
        loadStarted = false
        state.intValue = 0
    }

    companion object {
        const val INIT_WAIT_MS = 15_000L
        const val LOAD_TIMEOUT_MS = 15_000L
        const val RETRY_AFTER_FAIL_MS = 60_000L
    }
}

private object UnityBanners {
    private val spots = HashMap<String, UnityBannerSpot>()
    fun spot(key: String) = spots.getOrPut(key) { UnityBannerSpot(key) }
    fun release(activity: Activity) = bannerMain.post { spots.values.forEach { if (it.owner === activity) it.drop() } }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Shows a 320x50 banner centred in a full-width dark strip. */
@Composable
private fun BannerStrip(modifier: Modifier, view: android.view.View) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(factory = { view }, modifier = Modifier.width(320.dp).height(50.dp))
    }
}

/** Asks Unity for this spot; the slot remains empty while loading or when no ad is available. */
@Composable
private fun UnityBannerOrWait(spotKey: String, modifier: Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    val spot = remember(spotKey) { UnityBanners.spot(spotKey) }
    DisposableEffect(activity, spotKey) {
        spot.request(activity)
        onDispose { if (activity.isFinishing || activity.isDestroyed) UnityBanners.release(activity) }
    }
    val state = spot.state.intValue
    if (state == 1 || state == 3) {
        // Kept on screen while it loads, so Unity sees a visible, attached banner.
        val view = remember(spot, spot.viewVersion.intValue) { spot.takeView() }
        if (view != null) BannerStrip(modifier, view)
    }
}

/**
 * Banner at the top of the Skin Pack (its own row, never over other content).
 * Unity banner (BP_Banner_Android) only.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    UnityBannerOrWait("top", modifier)
}

/**
 * Unity banner for a spot between the skins; no other network is used as a fallback.
 */
@Composable
fun GridBannerAd(spotKey: String, modifier: Modifier = Modifier) {
    UnityBannerOrWait(spotKey, modifier)
}
