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
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.unity3d.ads.UnityAds
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

/**
 * Your AdMob BANNER ad unit. Used as the backup when Unity has no banner.
 * If this is ever left empty, the top slot shows a small native ad instead.
 */
const val ADMOB_PRODUCTION_BANNER_UNIT_ID = "ca-app-pub-1017076635200974/6098109566"
internal const val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

/** Your Unity banner placement (Unity dashboard > Monetization > Ad Units). Tried first. */
const val UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
private const val UNITY_BANNER_TAG = "ZipperUnityBanner"
private const val ADMOB_BANNER_TAG = "ZipperAdMobBanner"

private val bannerMain = Handler(Looper.getMainLooper())

/**
 * One Unity banner for one ad spot. Every spot (top of the Skin Pack, and each spot between the
 * skins) keeps its own banner, so scrolling or reopening the pack doesn't reload it.
 * Unity is started at app launch (RewardedAds.kt), so here we only wait for it to be ready.
 */
private class UnityBannerSpot(val key: String) {
    private var view: BannerView? = null
    var owner: Activity? = null
        private set
    private var loading = false
    private var failedAt = 0L

    /** 0 = loading, 1 = loaded, 2 = failed (show AdMob). */
    val state = mutableIntStateOf(0)

    fun request(activity: Activity) = bannerMain.post {
        // A new screen (e.g. after a restart) needs its own banner.
        if (owner != null && owner !== activity) drop()
        if (state.intValue == 1 && view != null) return@post
        if (loading) return@post
        if (state.intValue == 2 && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_FAIL_MS) return@post
        state.intValue = 0
        loading = true
        owner = activity
        waitForInit(activity, SystemClock.elapsedRealtime())
    }

    private fun waitForInit(activity: Activity, startedAt: Long) {
        if (owner !== activity) { loading = false; return }
        if (UnityAds.isInitialized) { load(activity); return }
        if (SystemClock.elapsedRealtime() - startedAt > INIT_WAIT_MS) {
            fail("Unity not ready after ${INIT_WAIT_MS / 1000}s")
            return
        }
        bannerMain.postDelayed({ waitForInit(activity, startedAt) }, 500)
    }

    private fun load(activity: Activity) {
        try {
            val banner = BannerView(activity, UNITY_BANNER_PLACEMENT, UnityBannerSize(320, 50))
            banner.setListener(object : BannerView.Listener() {
                override fun onBannerLoaded(bannerAdView: BannerView?) {
                    bannerMain.post { loading = false; state.intValue = 1 }
                }

                override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                    bannerMain.post {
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
        Log.e(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT ($key) failed: $reason (showing AdMob)")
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

    fun drop() {
        try { view?.destroy() } catch (_: Throwable) {}
        view = null
        owner = null
        loading = false
        state.intValue = 0
    }

    companion object {
        const val INIT_WAIT_MS = 15_000L
        const val RETRY_AFTER_FAIL_MS = 60_000L
    }
}

private object UnityBanners {
    private val spots = HashMap<String, UnityBannerSpot>()
    fun spot(key: String) = spots.getOrPut(key) { UnityBannerSpot(key) }
    fun release(activity: Activity) = bannerMain.post { spots.values.forEach { if (it.owner === activity) it.drop() } }
}

/** AdMob backup banners for the spots between skins (the top spot uses the one preloaded in AdCache). */
private object AdMobSpotBanners {
    private val views = HashMap<String, AdView>()
    private val loaded = HashSet<String>()
    val version = mutableIntStateOf(0)

    fun request(context: Context, key: String) {
        if (views.containsKey(key)) return
        val unit = if (ADMOB_TEST_MODE) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_PRODUCTION_BANNER_UNIT_ID
        if (unit.isBlank()) return
        val view = AdView(context.applicationContext)
        view.adUnitId = unit
        view.setAdSize(AdSize.BANNER) // 320x50, same size as the Unity banner
        view.adListener = object : AdListener() {
            override fun onAdLoaded() { loaded += key; version.intValue += 1 }
            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.e(ADMOB_BANNER_TAG, "AdMob banner ($key) failed: ${error.code} ${error.message}")
                if (key !in loaded) {
                    views.remove(key)
                    view.destroy()
                }
            }
        }
        views[key] = view
        view.loadAd(AdRequest.Builder().build())
    }

    fun loadedView(key: String): AdView? {
        if (key !in loaded) return null
        val v = views[key] ?: return null
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }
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

/**
 * Asks Unity for a banner for this spot. Returns true if the Unity banner is showing, or if we
 * are still waiting for Unity (the space stays empty instead of flashing an AdMob ad).
 */
@Composable
private fun UnityBannerOrWait(spotKey: String, modifier: Modifier): Boolean {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return false
    val spot = remember(spotKey) { UnityBanners.spot(spotKey) }
    DisposableEffect(activity, spotKey) {
        spot.request(activity)
        onDispose { if (activity.isFinishing || activity.isDestroyed) UnityBanners.release(activity) }
    }
    return when (spot.state.intValue) {
        1 -> {
            val view = remember(spot.state.intValue) { spot.loadedView() }
            if (view != null) { BannerStrip(modifier, view); true } else false
        }
        0 -> true
        else -> false
    }
}

/**
 * Banner at the top of the Skin Pack (its own row, never over other content).
 * Unity banner (BP_Banner_Android) first; if Unity has no banner, your AdMob banner shows instead.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context); AdCache.topUp() }
    if (UnityBannerOrWait("top", modifier)) return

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

/**
 * Banner for a spot between the skins (this replaced the native ads there).
 * Unity banner first; AdMob banner as backup; nothing if neither has an ad.
 */
@Composable
fun GridBannerAd(spotKey: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context) }
    if (UnityBannerOrWait(spotKey, modifier)) return

    LaunchedEffect(spotKey) { AdMobSpotBanners.request(context, spotKey) }
    val version = AdMobSpotBanners.version.intValue
    val view = remember(spotKey, version) { AdMobSpotBanners.loadedView(spotKey) } ?: return
    BannerStrip(modifier, view)
}
