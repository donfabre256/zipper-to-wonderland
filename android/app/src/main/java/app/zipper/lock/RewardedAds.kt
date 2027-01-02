package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions

val ADMOB_TEST_MODE: Boolean get() = DevOptions.testAds // false = your real ad units. Never click your own ads.
const val ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID = "ca-app-pub-1017076635200974/8277185387"
internal const val ADMOB_TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
private const val ADMOB_ADS_TAG = "ZipperAdMobAds"

// ---------- Unity rewarded ads (tried first; AdMob is the backup) ----------
const val UNITY_GAME_ID = "800418475"
/** false = real Unity ads. Set true only while testing. Never click your own ads. */
val UNITY_TEST_MODE: Boolean get() = DevOptions.testAds // set in hidden Developer options
/**
 * Your Unity rewarded placement. Both names used in this app before are tried, in this order,
 * so it works whichever one your Unity dashboard (Monetization > Ad Units) shows.
 */
val UNITY_REWARDED_PLACEMENTS = listOf("Rewarded_Android", "BP_Rewarded_Android")
private const val UNITY_TAG = "ZipperUnityAds"

private object UnityRewarded {
    private val main = Handler(Looper.getMainLooper())
    private var initStarted = false
    private var initDone = false
    private var initError: String? = null
    private val waiting = mutableListOf<(String?) -> Unit>()
    /** Placement that has an ad loaded and ready to show, or null. */
    private var ready: String? = null
    private var loading = false
    private val loadWaiters = mutableListOf<(String?) -> Unit>()

    fun init(context: Context, then: (String?) -> Unit = {}) = main.post {
        DevOptions.load(context)
        if (initDone || UnityAds.isInitialized) { initDone = true; then(null); return@post }
        waiting += then
        if (initStarted) return@post
        initStarted = true
        try {
            UnityAds.initialize(context.applicationContext, UNITY_GAME_ID, UNITY_TEST_MODE,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() = main.post { finishInit(null) }.let {}
                    override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError?, message: String?) =
                        main.post { finishInit("$error: $message") }.let {}
                })
        } catch (e: Throwable) {
            finishInit(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun finishInit(error: String?) {
        initStarted = false
        initDone = error == null
        initError = error
        if (error != null) Log.e(UNITY_TAG, "Unity init failed: $error")
        else preload()
        val list = waiting.toList(); waiting.clear()
        list.forEach { it(error) }
    }

    /** Loads one ad in the background, so the next Watch Ad tap can show it instantly. */
    fun preload() = main.post { if (ready == null && initDone) load(0) }

    /** Calls [done] with a ready placement, or null if Unity has no ad right now. */
    fun get(done: (String?) -> Unit) = main.post {
        val r = ready
        if (r != null) { done(r); return@post }
        loadWaiters += done
        load(0)
    }

    private fun load(index: Int) {
        if (index == 0 && loading) return
        if (index >= UNITY_REWARDED_PLACEMENTS.size) {
            loading = false
            val list = loadWaiters.toList(); loadWaiters.clear()
            list.forEach { it(null) }
            return
        }
        loading = true
        val placement = UNITY_REWARDED_PLACEMENTS[index]
        UnityAds.load(placement, object : IUnityAdsLoadListener {
            override fun onUnityAdsAdLoaded(placementId: String?) = main.post {
                loading = false
                ready = placement
                val list = loadWaiters.toList(); loadWaiters.clear()
                list.forEach { it(placement) }
            }.let {}

            override fun onUnityAdsFailedToLoad(placementId: String?, error: UnityAds.UnityAdsLoadError?, message: String?) =
                main.post {
                    Log.e(UNITY_TAG, "Unity load failed ($placement): $error $message")
                    load(index + 1)
                }.let {}
        })
    }

    fun used() { ready = null }
}

/** Starts AdMob and Unity and preloads ads, without slowing app start. */
fun initAdMob(context: Context) {
    DevOptions.load(context)
    AdCache.start(context)
    UnityRewarded.init(context)
}

/**
 * Shows a rewarded ad: Unity first, AdMob if Unity has none.
 * The reward is granted only after the ad is watched to the end.
 */
fun showRewardedAd(
    activity: Activity,
    onLoading: (Boolean) -> Unit,
    onReward: () -> Unit,
    onFail: (String) -> Unit,
) {
    onLoading(true)
    UnityRewarded.init(activity) { initError ->
        if (initError != null) { showAdMobRewarded(activity, onLoading, onReward, onFail); return@init }
        UnityRewarded.get { placement ->
            if (placement == null || activity.isFinishing) showAdMobRewarded(activity, onLoading, onReward, onFail)
            else presentUnity(activity, placement, onLoading, onReward, onFail)
        }
    }
}

private fun presentUnity(
    activity: Activity,
    placement: String,
    onLoading: (Boolean) -> Unit,
    onReward: () -> Unit,
    onFail: (String) -> Unit,
) {
    UnityRewarded.used()
    UnityAds.show(activity, placement, UnityAdsShowOptions(), object : IUnityAdsShowListener {
        override fun onUnityAdsShowStart(placementId: String?) { activity.runOnUiThread { onLoading(false) } }
        override fun onUnityAdsShowClick(placementId: String?) = Unit
        override fun onUnityAdsShowFailure(placementId: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
            Log.e(UNITY_TAG, "Unity show failed ($placementId): $error $message")
            // Try Google instead of leaving the user stuck.
            activity.runOnUiThread { showAdMobRewarded(activity, onLoading, onReward, onFail) }
            UnityRewarded.preload()
        }
        override fun onUnityAdsShowComplete(placementId: String?, state: UnityAds.UnityAdsShowCompletionState?) {
            activity.runOnUiThread {
                onLoading(false)
                if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) onReward()
                else onFail("Watch the full ad to unlock.")
            }
            // Have the next one ready (video and gallery skins need 2 ads in a row).
            UnityRewarded.preload()
        }
    })
}

/** AdMob rewarded ad, instantly when one is preloaded. */
private fun showAdMobRewarded(
    activity: Activity,
    onLoading: (Boolean) -> Unit,
    onReward: () -> Unit,
    onFail: (String) -> Unit,
) {
    AdCache.start(activity)
    val ready = AdCache.takeRewarded()
    if (ready != null) {
        presentRewarded(activity, ready, onLoading, onReward, onFail)
        return
    }
    onLoading(true)
    val adUnitId = if (ADMOB_TEST_MODE) ADMOB_TEST_REWARDED_AD_UNIT_ID else ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID
    RewardedAd.load(
        activity,
        adUnitId,
        AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                presentRewarded(activity, ad, onLoading, onReward, onFail)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.e(ADMOB_ADS_TAG, "Rewarded ad failed to load: ${error.message}")
                activity.runOnUiThread {
                    onLoading(false)
                    onFail("No ad available right now. Try again in a minute.")
                }
            }
        },
    )
}

private fun presentRewarded(
    activity: Activity,
    ad: RewardedAd,
    onLoading: (Boolean) -> Unit,
    onReward: () -> Unit,
    onFail: (String) -> Unit,
) {
    var rewardEarned = false
    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdShowedFullScreenContent() {
            activity.runOnUiThread { onLoading(false) }
        }

        override fun onAdFailedToShowFullScreenContent(error: AdError) {
            Log.e(ADMOB_ADS_TAG, "Rewarded ad failed to show: ${error.message}")
            activity.runOnUiThread {
                onLoading(false)
                onFail("No ad available right now. Try again in a minute.")
            }
            AdCache.topUp()
        }

        override fun onAdDismissedFullScreenContent() {
            activity.runOnUiThread {
                onLoading(false)
                if (rewardEarned) onReward()
                else onFail("Watch the full ad to unlock.")
            }
            AdCache.topUp()
        }
    }
    ad.show(activity) { _ -> rewardEarned = true }
}
