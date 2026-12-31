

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
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.unity3d.ads.UnityAds
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

/*
 * Banner order (every banner spot):  1. Unity  ->  2. Start.io  ->  3. AdMob
 * Each network is only asked when the one before it has no banner.
 */

/**
 * Your Start.io App ID (Start.io portal > Apps > your app). While this is left as the
 * placeholder, Start.io is skipped and banners go straight from Unity to AdMob.
 */
const val START_IO_APP_ID = "211864523"
private const val START_IO_TAG = "ZipperStartIoBanner"

/**
 * Your AdMob BANNER ad unit. Used as the last backup when Unity and Start.io have no banner.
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
 * TEMPORARY: true shows a small grey line under the top banner saying what Unity and AdMob
 * answered, so you can see why no banner shows. Set back to false before giving the app to users.
 */
val BANNER_DEBUG: Boolean get() = DevOptions.bannerStatus
private val unityStatus = mutableStateOf("Unity: waiting for start-up")
private val startIoStatus = mutableStateOf("Start.io: not needed yet")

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
    /** True once the banner has left the screen (pack closed or scrolled away). */
    private var detached = false

    /** 0 = waiting for Unity, 3 = on screen and loading, 1 = loaded, 2 = failed (show AdMob). */
    val state = mutableIntStateOf(0)
    /** Goes up each time a new BannerView is made, so the screen picks up the new one. */
    val viewVersion = mutableIntStateOf(0)

    fun request(activity: Activity) = bannerMain.post {
        // A new screen (e.g. after a restart) needs its own banner.
        if (owner != null && owner !== activity) drop()
        // A banner that went off screen often comes back blank, so ask for a fresh one.
        if (view != null && detached) drop()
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
                        Log.i(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT ($key) loaded")
                        busy = false
                        if (key == "top") unityStatus.value = "Unity: banner loaded"
                        if (view === banner) state.intValue = 1
                    }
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
            // Load only once the banner is really attached to the visible screen.
            banner.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    if (view === banner) detached = false
                    if (loadStarted || view !== banner) return
                    loadStarted = true
                    v.post {
                        try { banner.load() } catch (e: Throwable) {
                            view = null
                            fail(e.message ?: e.javaClass.simpleName)
                        }
                    }
                }
                override fun onViewDetachedFromWindow(v: android.view.View) { if (view === banner) detached = true }
            })
            loadStarted = false
            detached = false
            view = banner
            viewVersion.intValue += 1
            if (key == "top") unityStatus.value = "Unity: started, loading banner…"
            state.intValue = 3 // the screen now places it; load() runs once it is attached
        } catch (e: Throwable) {
            view = null
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(reason: String) {
        Log.e(UNITY_BANNER_TAG, "Unity banner $UNITY_BANNER_PLACEMENT ($key) failed: $reason (trying Start.io)")
        if (key == "top") unityStatus.value = "Unity failed: $reason"
        busy = false
        loadStarted = false
        failedAt = SystemClock.elapsedRealtime()
        state.intValue = 2
    }

    /** The banner (loading or loaded), taken off any old parent so it can be placed again. */
    fun takeView(): BannerView? {
        val v = view ?: return null
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    fun drop() {
        try { view?.destroy() } catch (_: Throwable) {}
        view = null
        owner = null
        busy = false
        loadStarted = false
        detached = false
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

/** Starts the Start.io SDK once. Its pop-up (interstitial) ads are switched off: banners only. */
private object StartIo {
    private var started = false
    val enabled: Boolean get() = START_IO_APP_ID.isNotBlank() && START_IO_APP_ID.all { it.isDigit() }

    fun start(context: Context): Boolean {
        if (!enabled) return false
        if (started) return true
        return try {
            StartAppSDK.setTestAdsEnabled(DevOptions.testAds) // hidden Developer options > Test ads
            StartAppAd.disableAutoInterstitial()
            StartAppSDK.init(context.applicationContext, START_IO_APP_ID)
            StartAppAd.disableAutoInterstitial() // never show full-screen ads over the zipper lock
            started = true
            true
        } catch (e: Throwable) {
            Log.e(START_IO_TAG, "Start.io could not start: ${e.message}")
            startIoStatus.value = "Start.io could not start: ${e.message}"
            false
        }
    }
}

/**
 * One Start.io banner for one ad spot, used when Unity has no banner. Start.io loads its banner
 * by itself once it is on screen, so it is placed in the 320x50 box first, like the Unity one.
 */
private class StartIoBannerSpot(val key: String) {
    private var view: Banner? = null
    var owner: Activity? = null
        private set
    private var failedAt = 0L
    private var gotAd = false
    private var detached = false

    /** 0 = not asked yet, 3 = on screen and loading, 1 = loaded, 2 = failed (show AdMob). */
    val state = mutableIntStateOf(0)
    val viewVersion = mutableIntStateOf(0)

    fun request(activity: Activity) = bannerMain.post {
        if (owner != null && owner !== activity) drop()
        // Came back on screen after leaving it: show a fresh banner instead of a blank one.
        if (view != null && detached) drop()
        if (view != null && (state.intValue == 1 || state.intValue == 3)) return@post
        if (state.intValue == 2 && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_FAIL_MS) return@post
        if (!StartIo.start(activity)) { fail("not set up"); return@post }
        try {
            owner = activity
            gotAd = false
            val banner = Banner(activity)
            banner.setBannerListener(object : BannerListener {
                override fun onReceiveAd(v: android.view.View?) {
                    bannerMain.post {
                        if (view !== banner) return@post
                        Log.i(START_IO_TAG, "Start.io banner ($key) loaded")
                        gotAd = true
                        if (key == "top") startIoStatus.value = "Start.io: banner loaded"
                        state.intValue = 1
                    }
                }
                override fun onFailedToReceiveAd(v: android.view.View?) {
                    bannerMain.post {
                        if (view !== banner) return@post
                        // A later refresh that fails keeps the ad already showing.
                        if (gotAd) return@post
                        view = null
                        fail(banner.errorMessage ?: "no ad")
                    }
                }
                override fun onImpression(v: android.view.View?) {}
                override fun onClick(v: android.view.View?) {}
            })
            banner.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) { if (view === banner) detached = false }
                override fun onViewDetachedFromWindow(v: android.view.View) { if (view === banner) detached = true }
            })
            detached = false
            view = banner
            viewVersion.intValue += 1
            if (key == "top") startIoStatus.value = "Start.io: loading banner…"
            state.intValue = 3
            // If Start.io never answers, move on to AdMob.
            bannerMain.postDelayed({
                if (view === banner && state.intValue == 3) { view = null; fail("no answer in ${LOAD_TIMEOUT_MS / 1000}s") }
            }, LOAD_TIMEOUT_MS)
        } catch (e: Throwable) {
            view = null
            fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun fail(reason: String) {
        Log.e(START_IO_TAG, "Start.io banner ($key) failed: $reason (showing AdMob)")
        if (key == "top") startIoStatus.value = "Start.io failed: $reason"
        failedAt = SystemClock.elapsedRealtime()
        state.intValue = 2
    }

    fun takeView(): Banner? {
        val v = view ?: return null
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    fun drop() {
        view?.let { (it.parent as? ViewGroup)?.removeView(it) }
        view = null
        owner = null
        gotAd = false
        detached = false
        state.intValue = 0
    }

    companion object {
        const val LOAD_TIMEOUT_MS = 15_000L
        const val RETRY_AFTER_FAIL_MS = 60_000L
    }
}

private object StartIoBanners {
    private val spots = HashMap<String, StartIoBannerSpot>()
    fun spot(key: String) = spots.getOrPut(key) { StartIoBannerSpot(key) }
    fun release(activity: Activity) = bannerMain.post { spots.values.forEach { if (it.owner === activity) it.drop() } }
}

/** AdMob backup banners for the spots between skins (the top spot uses the one preloaded in AdCache). */
private object AdMobSpotBanners {
    private val views = HashMap<String, AdView>()
    private val loaded = HashSet<String>()
    val version = mutableIntStateOf(0)

    /** Spots whose banner left the screen; they get a fresh ad the next time they show. */
    private val detached = HashSet<String>()

    fun request(context: Context, key: String) {
        if (key in detached && views[key]?.isAttachedToWindow != true) {
            detached -= key
            loaded -= key
            views.remove(key)?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
            version.intValue += 1
        }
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
        view.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) { detached -= key }
            override fun onViewDetachedFromWindow(v: android.view.View) { if (views[key] === view) detached += key }
        })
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
    val state = spot.state.intValue
    if (state == 1 || state == 3) {
        // Kept on screen while it loads, so Unity sees a visible, attached banner.
        val view = remember(spot, spot.viewVersion.intValue) { spot.takeView() }
        if (view != null) { BannerStrip(modifier, view); return true }
        return false
    }
    return state == 0
}

/**
 * Asks Start.io for a banner for this spot (only called once Unity has failed). Returns true if
 * the Start.io banner is showing or still loading; false means go on to AdMob.
 */
@Composable
private fun StartIoBannerOrWait(spotKey: String, modifier: Modifier): Boolean {
    if (!StartIo.enabled) return false
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return false
    val spot = remember(spotKey) { StartIoBanners.spot(spotKey) }
    DisposableEffect(activity, spotKey) {
        spot.request(activity)
        onDispose { if (activity.isFinishing || activity.isDestroyed) StartIoBanners.release(activity) }
    }
    val state = spot.state.intValue
    if (state == 1 || state == 3) {
        val view = remember(spot, spot.viewVersion.intValue) { spot.takeView() }
        if (view != null) { BannerStrip(modifier, view); return true }
        return false
    }
    return state == 0
}

/**
 * Banner at the top of the Skin Pack (its own row, never over other content).
 * Unity banner (BP_Banner_Android) first, then Start.io, then your AdMob banner.
 */
@Composable
fun BannerAdSlot(modifier: Modifier = Modifier) {
    if (!BANNER_DEBUG) { BannerAdSlotInner(modifier); return }
    Column(modifier.fillMaxWidth()) {
        BannerAdSlotInner(Modifier)
        Text(
            "${unityStatus.value}  |  ${startIoStatus.value}  |  ${AdCache.bannerStatus.value}",
            color = Color(0xFF9A9AA8), fontSize = 10.sp, lineHeight = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun BannerAdSlotInner(modifier: Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context); AdCache.topUp() }
    if (UnityBannerOrWait("top", modifier)) return
    if (StartIoBannerOrWait("top", modifier)) return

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
 * Unity banner first, then Start.io, then AdMob; nothing if none of them has an ad.
 */
@Composable
fun GridBannerAd(spotKey: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AdCache.start(context) }
    if (UnityBannerOrWait(spotKey, modifier)) return
    if (StartIoBannerOrWait(spotKey, modifier)) return

    LaunchedEffect(spotKey) { AdMobSpotBanners.request(context, spotKey) }
    val version = AdMobSpotBanners.version.intValue
    val view = remember(spotKey, version) { AdMobSpotBanners.loadedView(spotKey) } ?: return
    BannerStrip(modifier, view)
}

