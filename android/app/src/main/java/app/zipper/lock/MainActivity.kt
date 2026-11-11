package app.zipper.lock

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private var nativeAd: NativeAd? = null

    companion object {
        const val APP_URL = "https://zipper-to-wonderland.lovable.app"
        const val NATIVE_AD_UNIT_ID = "ca-app-pub-1017076635200974/7136822122"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        MobileAds.initialize(this) {}

        val rootLayout = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
        }

        // Fullscreen view displaying the preview with sound, vibration, and skins
        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                displayZoomControls = false
                builtInZoomControls = false
            }

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // Suppress Lovable badge completely
                    val hideBadgeJs = """
                        (function() {
                            var style = document.createElement('style');
                            style.innerHTML = '#lovable-badge, [id*="lovable"], a[href*="lovable.dev"], div[class*="lovable"] { display: none !important; opacity: 0 !important; pointer-events: none !important; }';
                            document.head.appendChild(style);
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(hideBadgeJs, null)
                }
            }
        }
        rootLayout.addView(webView)

        // Native AdMob Ad container at the bottom
        val adContainer = FrameLayout(this).apply {
            val params = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.gravity = android.view.Gravity.BOTTOM
            layoutParams = params
        }
        rootLayout.addView(adContainer)

        setContentView(rootLayout)
        webView.loadUrl(APP_URL)

        loadNativeAd(adContainer)
    }

    private fun loadNativeAd(container: FrameLayout) {
        val adLoader = AdLoader.Builder(this, NATIVE_AD_UNIT_ID)
            .forNativeAd { ad ->
                nativeAd?.destroy()
                nativeAd = ad
                renderNativeAd(container, ad)
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {}
            })
            .build()

        adLoader.loadAd(AdRequest.Builder().build())
    }

    private fun renderNativeAd(container: FrameLayout, ad: NativeAd) {
        val nativeAdView = NativeAdView(this)
        val density = resources.displayMetrics.density
        val pad = (8 * density).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.parseColor("#1E293B"))
        }

        val badge = TextView(this).apply {
            text = "Ad"
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#F59E0B"))
            setPadding((4 * density).toInt(), 0, (4 * density).toInt(), 0)
        }
        card.addView(badge)

        val iconView = ImageView(this)
        val iconParams = LinearLayout.LayoutParams((36 * density).toInt(), (36 * density).toInt()).apply {
            marginStart = pad
        }
        card.addView(iconView, iconParams)
        if (ad.icon != null) {
            iconView.setImageDrawable(ad.icon!!.drawable)
            nativeAdView.iconView = iconView
        } else {
            iconView.visibility = View.GONE
        }

        val headlineView = TextView(this).apply {
            text = ad.headline
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 2
        }
        val headlineParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = pad
            marginEnd = pad
        }
        card.addView(headlineView, headlineParams)
        nativeAdView.headlineView = headlineView

        if (ad.callToAction != null) {
            val ctaButton = Button(this).apply {
                text = ad.callToAction
                textSize = 11f
                setBackgroundColor(Color.parseColor("#3B82F6"))
                setTextColor(Color.WHITE)
            }
            card.addView(ctaButton)
            nativeAdView.callToActionView = ctaButton
        }

        nativeAdView.addView(card)
        nativeAdView.setNativeAd(ad)

        container.removeAllViews()
        container.addView(nativeAdView)
    }

    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        nativeAd?.destroy()
        super.onDestroy()
    }
}
