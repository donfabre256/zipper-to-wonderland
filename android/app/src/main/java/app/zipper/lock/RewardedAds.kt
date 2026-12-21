package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

const val ADMOB_TEST_MODE = false // false = your real ad units. Never click your own ads.
const val ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID = "ca-app-pub-1017076635200974/8277185387"
internal const val ADMOB_TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
private const val ADMOB_ADS_TAG = "ZipperAdMobAds"

/** Starts AdMob and preloads the Skin Pack ads and one rewarded ad, without slowing app start. */
fun initAdMob(context: Context) {
    AdCache.start(context)
}

/** Shows an AdMob rewarded ad, instantly when one is preloaded; the reward is granted only after onUserEarnedReward. */
fun showRewardedAd(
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
                    onFail("No ad loaded: ${error.message}")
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
                onFail("Ad could not play: ${error.message}")
            }
            AdCache.topUp()
        }

        override fun onAdDismissedFullScreenContent() {
            activity.runOnUiThread {
                onLoading(false)
                if (rewardEarned) onReward()
                else onFail("Watch the full ad to unlock.")
            }
            // Have the next one ready (gallery skins need 2 ads in a row).
            AdCache.topUp()
        }
    }
    ad.show(activity) { _ -> rewardEarned = true }
}
