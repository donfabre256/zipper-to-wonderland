package app.zipper.lock

import android.app.Activity
import android.content.Context
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions

const val UNITY_GAME_ID = "800418475"
const val UNITY_REWARDED_PLACEMENT = "BP_Rewarded_Android"
/** Live ads. Set true only while testing on your own phone. */
const val UNITY_TEST_MODE = false

fun initUnityAds(context: Context) {
    if (UnityAds.isInitialized) return
    UnityAds.initialize(context.applicationContext, UNITY_GAME_ID, UNITY_TEST_MODE, object : IUnityAdsInitializationListener {
        override fun onInitializationComplete() {}
        override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError?, message: String?) {}
    })
}

/** Loads and shows a Unity rewarded ad; onReward fires only when the ad is watched to the end. */
fun showRewardedAd(activity: Activity, onReward: () -> Unit, onFail: (String) -> Unit) {
    initUnityAds(activity)
    UnityAds.load(UNITY_REWARDED_PLACEMENT, object : IUnityAdsLoadListener {
        override fun onUnityAdsAdLoaded(placementId: String?) {
            UnityAds.show(activity, UNITY_REWARDED_PLACEMENT, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(placementId: String?, error: UnityAds.UnityAdsShowError?, message: String?) =
                    activity.runOnUiThread { onFail("No ad available right now, try again soon.") }
                override fun onUnityAdsShowStart(placementId: String?) {}
                override fun onUnityAdsShowClick(placementId: String?) {}
                override fun onUnityAdsShowComplete(placementId: String?, state: UnityAds.UnityAdsShowCompletionState?) =
                    activity.runOnUiThread {
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) onReward()
                        else onFail("Watch the full ad to unlock.")
                    }
            })
        }
        override fun onUnityAdsFailedToLoad(placementId: String?, error: UnityAds.UnityAdsLoadError?, message: String?) =
            activity.runOnUiThread { onFail("No ad available right now, try again soon.") }
    })
}
