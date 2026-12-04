package app.zipper.lock

import android.app.Activity
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

// TODO: replace with your own AdMob *Rewarded* ad unit ID. This is Google's official test rewarded unit.
const val ADMOB_REWARDED_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

/** Loads and shows an AdMob rewarded ad; onReward fires only when the user earns the reward. */
fun showRewardedAd(activity: Activity, onReward: () -> Unit, onFail: (String) -> Unit) {
    RewardedAd.load(activity, ADMOB_REWARDED_UNIT_ID, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
        override fun onAdFailedToLoad(error: LoadAdError) = onFail("No ad available right now, try again soon.")
        override fun onAdLoaded(ad: RewardedAd) {
            var earned = false
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() { if (earned) onReward() else onFail("Watch the full ad to unlock.") }
            }
            ad.show(activity) { earned = true }
        }
    })
}
