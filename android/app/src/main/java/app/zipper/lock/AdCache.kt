package app.zipper.lock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Loads ads as soon as the app opens and keeps them ready, so the Skin Pack shows them at once
 * and "Watch Ad" plays without waiting. Ads are kept for under an hour (AdMob's freshness limit).
 */
object AdCache {
    private const val TAG = "ZipperAdMob"
    private const val NATIVE_POOL = 3
    private const val MAX_AGE_MS = 55 * 60 * 1000L
    private const val RETRY_MS = 30_000L

    private class Timed<T>(val ad: T, val at: Long = SystemClock.elapsedRealtime()) {
        fun fresh() = SystemClock.elapsedRealtime() - at < MAX_AGE_MS
    }

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null

    // Native ads: a small ready pool, plus the ad each slot is showing so scrolling never reloads.
    private val pool = ArrayDeque<Timed<NativeAd>>()
    private val bySlot = HashMap<Int, Timed<NativeAd>>()
    private var nativeLoading = 0
    private var nativeRetry = false
    /** Bumps whenever a native ad arrives, so waiting slots fill in. */
    val nativeVersion = mutableIntStateOf(0)
    val lastNativeError = mutableStateOf<String?>(null)

    private var rewarded: Timed<RewardedAd>? = null
    private var rewardedLoading = false

    private var banner: AdView? = null
    private var bannerLoaded = false
    val bannerVersion = mutableIntStateOf(0)
    /** Last AdMob banner answer, shown under the banner while BANNER_DEBUG is on. */
    val bannerStatus = mutableStateOf("AdMob: not asked yet")

    /** When the phone last got internet (after waking up, Wi-Fi often takes a few seconds). */
    @Volatile var onlineAt = 0L
        private set
    /** Bumps each time internet comes back, so empty ad spots ask again right away. */
    val onlineVersion = mutableIntStateOf(0)

    private fun watchNetwork(context: Context) {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    main.post {
                        onlineAt = SystemClock.elapsedRealtime()
                        onlineVersion.intValue += 1
                        // Ads that failed while the phone was offline load now instead of waiting 30 s.
                        fillNative(); loadRewarded(); loadBanner()
                    }
                }
            })
        } catch (e: Throwable) { Log.e(TAG, "network watch", e) }
    }

    /** Safe to call many times; only the first call starts the SDK. */
    fun start(context: Context) {
        DevOptions.load(context) // test-ads switch from hidden Developer options
        if (app != null) return
        val appContext = context.applicationContext
        app = appContext
        // Google recommends starting the SDK off the main thread so the app opens without delay.
        Thread { try { MobileAds.initialize(appContext) {} } catch (e: Throwable) { Log.e(TAG, "init", e) } }.start()
        watchNetwork(appContext)
        topUp()
    }

    /** Refill everything that is missing or expired. */
    fun topUp() = main.post { fillNative(); loadRewarded(); loadBanner() }

    private fun nativeUnit() = if (ADMOB_TEST_MODE) ADMOB_TEST_NATIVE_UNIT_ID else ADMOB_PRODUCTION_NATIVE_UNIT_ID
    private fun rewardedUnit() = if (ADMOB_TEST_MODE) ADMOB_TEST_REWARDED_AD_UNIT_ID else ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID
    private fun bannerUnit() = if (ADMOB_TEST_MODE) ADMOB_TEST_BANNER_UNIT_ID else ADMOB_PRODUCTION_BANNER_UNIT_ID

    // ---------- Native ----------

    private fun fillNative() {
        val context = app ?: return
        while (pool.isNotEmpty() && !pool.first().fresh()) pool.removeFirst().ad.destroy()
        while (pool.size + nativeLoading < NATIVE_POOL) {
            nativeLoading += 1
            AdLoader.Builder(context, nativeUnit())
                .forNativeAd { ad ->
                    nativeLoading -= 1
                    pool.addLast(Timed(ad))
                    lastNativeError.value = null
                    nativeVersion.intValue += 1
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        nativeLoading -= 1
                        Log.e(TAG, "Native ad failed: ${error.code} ${error.message}")
                        lastNativeError.value = "AdMob ad not loaded (code ${error.code}: ${error.message})"
                        if (!nativeRetry) {
                            nativeRetry = true
                            main.postDelayed({ nativeRetry = false; fillNative() }, RETRY_MS)
                        }
                    }
                })
                .build()
                .loadAd(AdRequest.Builder().build())
        }
    }

    /** The ad for one slot in the Skin Pack: the same ad when the user scrolls back, a fresh one after an hour. */
    fun nativeFor(slot: Int): NativeAd? {
        if (app == null) return null
        bySlot[slot]?.let { if (it.fresh()) return it.ad else { it.ad.destroy(); bySlot.remove(slot) } }
        while (pool.isNotEmpty() && !pool.first().fresh()) pool.removeFirst().ad.destroy()
        val next = pool.removeFirstOrNull()
        main.post { fillNative() }
        if (next == null) return null
        bySlot[slot] = next
        return next.ad
    }

    // ---------- Rewarded ----------

    private fun loadRewarded() {
        val context = app ?: return
        if (rewardedLoading || rewarded?.fresh() == true) return
        rewardedLoading = true
        RewardedAd.load(context, rewardedUnit(), AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                rewardedLoading = false
                rewarded = Timed(ad)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                rewardedLoading = false
                Log.e(TAG, "Rewarded preload failed: ${error.code} ${error.message}")
                main.postDelayed({ loadRewarded() }, RETRY_MS)
            }
        })
    }

    /** A ready rewarded ad, or null if none is loaded yet. Starts loading the next one. */
    fun takeRewarded(): RewardedAd? {
        val ready = rewarded?.takeIf { it.fresh() }?.ad
        rewarded = null
        main.post { loadRewarded() }
        return ready
    }

    // ---------- Banner ----------

    private fun loadBanner() {
        val context = app ?: return
        val unit = bannerUnit()
        if (unit.isBlank() || banner != null) return
        val metrics = context.resources.displayMetrics
        // Skin Pack has about 16dp padding on each side.
        val widthDp = ((metrics.widthPixels / metrics.density).toInt() - 32).coerceAtLeast(300)
        val view = AdView(context)
        view.adUnitId = unit
        view.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp))
        view.adListener = object : AdListener() {
            override fun onAdLoaded() { bannerLoaded = true; bannerStatus.value = "AdMob: banner loaded"; bannerVersion.intValue += 1 }
            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.e(TAG, "Banner failed: ${error.code} ${error.message}")
                bannerStatus.value = "AdMob failed: ${error.code} ${error.message}"
                if (!bannerLoaded) {
                    banner = null
                    view.destroy()
                    main.postDelayed({ loadBanner() }, RETRY_MS)
                }
            }
        }
        banner = view
        view.loadAd(AdRequest.Builder().build())
    }

    /** The preloaded banner (it refreshes itself), detached so it can be placed in the Skin Pack. */
    fun bannerView(): AdView? {
        val view = banner?.takeIf { bannerLoaded } ?: return null
        (view.parent as? ViewGroup)?.removeView(view)
        return view
    }

    fun bannerHeightDp(): Int = banner?.adSize?.height ?: 0
}
