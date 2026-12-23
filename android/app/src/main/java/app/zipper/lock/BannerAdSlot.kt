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

/**
 * Your AdMob BANNER ad unit (Skin Pack banner). Used as the backup when Unity has no banner.
 * If this is ever left empty, the slot shows a small native ad instead.
 */
const val ADMOB_PRODUCTION_BANNER_UNIT_ID = "ca-app-pub-1017076635200974/6098109566"
internal const val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

/** Your Unity banner placement (Unity dashboard > Monetization > Ad Units). Tried first. */
const val UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
private const val UNITY_BANNER_TAG = "ZipperUnityBanner"

/**
 * Keeps one Unity banner for the Skin Pack so reopening the pack doesn't reload it.
 * Unity is started at app launch (RewardedAds.kt), so here we only wait for it to be ready.
 */
private object UnityBanner {
    private const val INIT_WAIT_MS = 15_000L
    private const val RETRY_AFTER_FAIL_MS = 60_000L
    private val main = Handler(Looper.getMainLooper())

    private var view: BannerView? = null
    private var owner: Activity? = null
    private var loading = false
    private var failedAt = 0L

    /** 0 = loading, 1 = loaded, 2 = failed (show AdMob). */
    val state = mutableIntStateOf(0)

    fun request(activity: Activity) {
        main.post {
            // A new screen (e.g. after rotation restarts) needs its own banner.
            if (owner != null && owner !== activity) drop()
            if (state.intValue == 1 && view != null) return@post
            if (loading) return@post
            if (state.intValue == 2 && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_FAIL_MS) return@post
            state.intValue = 0
            loading = true
            owner = activity
            waitForInit(activity, SystemClock.elapsedRealtime())
        }
    }

    private fun waitForInit(activity: Activity, startedAt: Long) {
        if (owner !== activity) { loading = false; return }
        if (UnityAds.isInitialized) { load(activity); return }
        if (SystemClock.elapsedRealtime() - startedAt > INIT_WAIT_MS) {
            fail("Unity not ready after ${INIT_WAIT_MS / 1000}s")
            return
        }
        main.postDelayed({ waitForInit(activity, startedAt) }, 500)
    }

    private fun load(activity: Activity) {
        try {
            val banner = BannerView(activity, UNITY_BANNER_PLACEMENT, UnityBannerSize(320, 50))
            banner.setListener(object : BannerView.Listener() {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    main.post {
                        loading = false
                        state.intValue = 1
                    }
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    main.post {
                        if (view === banner) {
                            view = null
                            try { banner.destroy() } catch (_: Throwable) {}
                        }
                        fail("${errorInfo?.errorCode}: ${errorInfo?.errorMessage}")
                    }
                }
            })
            view = banner
            banner.load()
        } catch (e: Throwable) {
            view = null
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(reason: String) {
        Log.e(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT failed: $reason (showing AdMob)")
        loading = false
        failedAt = SystemClock.elapsedRealtime()
        state.intValue = 2
    }

    /** The loaded banner, taken off any old parent so it can be placed again. */
    fun loadedView(): BannerView? {
        val v = view?.takeIf { state.intValue == 1 } ?: return null
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    private fun drop() {
        try { view?.destroy() } catch (_: Throwable) {}
        view = null
        owner = null
        loading = false
        state.intValue = 0
    }

    fun release(activity: Activity) = main.post { if (owner === activity) drop() }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Banner that sits in its own space in the Skin Pack (never floats over other content).
 * Unity banner (BP_Banner_Android) first; if Unity has no banner, your AdMob banner shows instead.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(Unit) { AdCache.start(context); AdCache.topUp() }

    if (activity != null) {
        DisposableEffect(activity) {
            UnityBanner.request(activity)
            onDispose { if (activity.isFinishing || activity.isDestroyed) UnityBanner.release(activity) }
        }
        when (UnityBanner.state.intValue) {
            1 -> {
                val view = remember(UnityBanner.state.intValue) { UnityBanner.loadedView() }
                if (view != null) {
                    Box(
                        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(factory = { view }, modifier = Modifier.width(320.dp).height(50.dp))
                    }
                    return
                }
            }
            0 -> return // Still asking Unity; keeps the space empty for a moment instead of flashing AdMob.
        }
    }
    AdMobBanner(modifier)
}

@Composable
private fun AdMobBanner(modifier: Modifier) {
    val unitId = if (ADMOB_TEST_MODE) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_PRODUCTION_BANNER_UNIT_ID
    if (unitId.isBlank()) {
        NativeAdCard(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
        return
    }
    val version = AdCache.bannerVersion.intValue
    val view = remember(version) { AdCache.bannerView() } ?: return
    AndroidView(
        factory = { view },
        modifier = modifier.fillMaxWidth().height(AdCache.bannerHeightDp().dp)
            .clip(RoundedCornerShape(12.dp)).background(Color(0xFF1A1A24)),
    )
}
