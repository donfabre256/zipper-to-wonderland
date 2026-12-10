package app.zipper.lock

import android.app.Activity
import android.content.Context
import android.util.Log
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions

const val UNITY_GAME_ID = "800418475"
const val UNITY_REWARDED_PLACEMENT = "BP_Rewarded_Android"
/** Keep test mode enabled while validating rewarded ads; turn off only for a production release. */
const val UNITY_TEST_MODE = true

private const val UNITY_ADS_TAG = "ZipperUnityAds"
private val initializationLock = Any()
private var initializationInProgress = false
private var initializationComplete = false
private val initializationCallbacks = mutableListOf<(String?) -> Unit>()

/** Initializes Unity once and lets callers wait for completion before requesting an ad. */
fun initUnityAds(context: Context) {
    ensureUnityAdsInitialized(context) { error ->
        if (error != null) Log.e(UNITY_ADS_TAG, "Unity Ads initialization failed: $error")
    }
}

private fun ensureUnityAdsInitialized(context: Context, callback: (String?) -> Unit) {
    var startInitialization = false
    var alreadyInitialized = false

    synchronized(initializationLock) {
        if (initializationComplete || UnityAds.isInitialized) {
            initializationComplete = true
            alreadyInitialized = true
        } else {
            initializationCallbacks += callback
            if (!initializationInProgress) {
                initializationInProgress = true
                startInitialization = true
            }
        }
    }

    if (alreadyInitialized) {
        callback(null)
        return
    }
    if (!startInitialization) return

    UnityAds.setDebugMode(UNITY_TEST_MODE)
    try {
        UnityAds.initialize(
            context.applicationContext,
            UNITY_GAME_ID,
            UNITY_TEST_MODE,
            object : IUnityAdsInitializationListener {
                override fun onInitializationComplete() = finishInitialization(null)

                override fun onInitializationFailed(
                    error: UnityAds.UnityAdsInitializationError?,
                    message: String?,
                ) = finishInitialization("$error: $message")
            },
        )
    } catch (error: Exception) {
        finishInitialization(error.message ?: error.javaClass.simpleName)
    }
}

private fun finishInitialization(error: String?) {
    val callbacks = synchronized(initializationLock) {
        initializationInProgress = false
        initializationComplete = error == null
        initializationCallbacks.toList().also { initializationCallbacks.clear() }
    }
    if (error != null) Log.e(UNITY_ADS_TAG, "Unity Ads initialization failed: $error")
    callbacks.forEach { it(error) }
}

/** Loads and shows a Unity rewarded ad; onReward fires only when the ad is watched to the end. */
fun showRewardedAd(activity: Activity, onReward: () -> Unit, onFail: (String) -> Unit) {
    ensureUnityAdsInitialized(activity) { initializationError ->
        if (initializationError != null) {
            activity.runOnUiThread { onFail("Ads are still starting. Please try again shortly.") }
            return@ensureUnityAdsInitialized
        }

        activity.runOnUiThread {
            UnityAds.load(UNITY_REWARDED_PLACEMENT, object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(placementId: String?) {
                    UnityAds.show(
                        activity,
                        UNITY_REWARDED_PLACEMENT,
                        UnityAdsShowOptions(),
                        object : IUnityAdsShowListener {
                            override fun onUnityAdsShowFailure(
                                placementId: String?,
                                error: UnityAds.UnityAdsShowError?,
                                message: String?,
                            ) {
                                Log.e(UNITY_ADS_TAG, "Unity ad show failed ($placementId): $error: $message")
                                activity.runOnUiThread { onFail("No ad available right now, try again soon.") }
                            }

                            override fun onUnityAdsShowStart(placementId: String?) = Unit
                            override fun onUnityAdsShowClick(placementId: String?) = Unit

                            override fun onUnityAdsShowComplete(
                                placementId: String?,
                                state: UnityAds.UnityAdsShowCompletionState?,
                            ) {
                                activity.runOnUiThread {
                                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) onReward()
                                    else onFail("Watch the full ad to unlock.")
                                }
                            }
                        },
                    )
                }

                override fun onUnityAdsFailedToLoad(
                    placementId: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?,
                ) {
                    Log.e(UNITY_ADS_TAG, "Unity ad load failed ($placementId): $error: $message")
                    activity.runOnUiThread { onFail("No ad available right now, try again soon.") }
                }
            })
        }
    }
}
