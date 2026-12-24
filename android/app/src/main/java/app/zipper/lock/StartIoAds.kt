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

    fun initialize(context: Context) {
        if (initializationStarted) return
        initializationStarted = true
        try {
            StartAppSDK.initParams(context.applicationContext, APP_ID)
                .setCallback {
                    main.post {
                        StartAppAd.disableAutoInterstitial()
                        initialized.value = true
                        Log.i(TAG, "Start.io SDK initialized; banner-only placements enabled")
                    }
                }
                .init()
        } catch (e: Exception) {
            initializationStarted = false
            Log.e(TAG, "Start.io SDK initialization failed", e)
        }
    }
}
