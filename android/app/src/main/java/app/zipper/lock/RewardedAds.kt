package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

const val ADMOB_TEST_MODE = true
const val ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID = "ca-app-pub-1017076635200974/8277185387"
private const val ADMOB_TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
private const val ADMOB_ADS_TAG = "ZipperAdMobAds"

/** Initializes AdMob once and lets the app continue while SDK startup completes. */
fun initAdMob(context: Context) {
    MobileAds.initialize(context) {}
}

/** Loads and shows an AdMob rewarded ad; the reward is granted only after onUserEarnedReward. */
fun showRewardedAd(
    activity: Activity,
    onLoading: (Boolean) -> Unit,
    onReward: () -> Unit,
    onFail: (String) -> Unit,
) {
    onLoading(true)
    val adUnitId = if (ADMOB_TEST_MODE) ADMOB_TEST_REWARDED_AD_UNIT_ID else ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID
    RewardedAd.load(
        activity,
        adUnitId,
        AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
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
                    }

                    override fun onAdDismissedFullScreenContent() {
                        activity.runOnUiThread {
                            onLoading(false)
                            if (rewardEarned) onReward()
                            else onFail("Watch the full ad to unlock.")
                        }
                    }
                }
                ad.show(activity) { _ ->
                    rewardEarned = true
                }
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
