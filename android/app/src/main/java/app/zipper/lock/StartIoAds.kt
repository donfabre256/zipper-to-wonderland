package app.zipper.lock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK

object StartIoAds {
    const val APP_ID = "211864523"
    private const val TAG = "ZipperStartIo"
    private val main = Handler(Looper.getMainLooper())
    private var initializationStarted = false
    val initialized = mutableStateOf(false)
    val bannerStatus = mutableStateOf("Start.io: waiting for initialization")

    fun initialize(context: Context) {
        if (initializationStarted) return
        initializationStarted = true
        try {
            DevOptions.load(context)
            StartAppSDK.setTestAdsEnabled(DevOptions.testAds)
            StartAppSDK.initParams(context.applicationContext, APP_ID)
                .setCallback {
                    main.post {
                        StartAppAd.disableAutoInterstitial()
                        initialized.value = true
                        bannerStatus.value = "Start.io: SDK initialized"
                        Log.i(TAG, "Start.io SDK initialized; banner-only placements enabled")
                    }
                }
                .init()
        } catch (e: Exception) {
            initializationStarted = false
            bannerStatus.value = "Start.io initialization failed: ${e.message ?: e.javaClass.simpleName}"
            Log.e(TAG, "Start.io SDK initialization failed", e)
        }
    }
}
