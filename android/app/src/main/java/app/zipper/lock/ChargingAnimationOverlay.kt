package app.zipper.lock

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

internal object ChargingAnimationOverlay {
    private const val TAG = "ChargeAnimationOverlay"
    private const val AUTO_DISMISS_MS = 12_000L
    private val main = Handler(Looper.getMainLooper())
    private var window: FrameLayout? = null
    private var manager: WindowManager? = null
    private var videoPlayer: VideoFabricPlayer? = null
    private var batteryText: TextView? = null
    private var dismissTask: Runnable? = null

    fun show(context: Context, preview: Boolean = false) {
        main.post { showOnMain(context.applicationContext, preview) }
    }

    fun hide() {
        main.post { hideOnMain() }
    }

    fun updateBattery(level: Int) {
        main.post { batteryText?.text = "${level.coerceIn(0, 100)}%" }
    }

    private fun showOnMain(context: Context, preview: Boolean) {
        if (window != null) return
        val source = ChargeSettings.video(context, ChargeSettings.choice(context)) ?: return
        if (!Settings.canDrawOverlays(context)) {
            Log.w(TAG, "Overlay permission is missing; open the app and allow display over other apps")
            Toast.makeText(context, "Allow Zipper Lock to display over other apps for charging animations.", Toast.LENGTH_LONG).show()
            return
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.BLACK)
            systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
            setOnClickListener { hideOnMain() }
        }
        val texture = TextureView(context).apply { isOpaque = false }
        val player = VideoFabricPlayer(
            context,
            source,
            onFrame = {},
            onError = {
                Log.e(TAG, "Charging video playback failed: $source")
                main.post { hideOnMain() }
            },
        ).apply {
            active = true
            foreground = true
        }
        texture.surfaceTextureListener = player
        player.bind(texture)
        texture.setOnClickListener { hideOnMain() }
        root.addView(texture, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))

        val percent = TextView(context).apply {
            text = "${currentBatteryLevel(context)}%"
            batteryText = this
            setTextColor(Color.WHITE)
            textSize = 34f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setShadowLayer(12f, 0f, 0f, 0xFF2EA8FF.toInt())
        }
        val hint = TextView(context).apply {
            text = "Tap anywhere to return to your phone"
            setTextColor(0xFFD8E7FF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
        }
        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xCC08101F.toInt())
                cornerRadius = dp(context, 18).toFloat()
                setStroke(dp(context, 1), 0xAA53C8FF.toInt())
            }
            setPadding(dp(context, 22), dp(context, 12), dp(context, 22), dp(context, 12))
            addView(percent, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            addView(hint, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
            setOnClickListener { hideOnMain() }
        }
        root.addView(details, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply { bottomMargin = dp(context, 44) })

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }

        try {
            wm.addView(root, layout)
        } catch (e: SecurityException) {
            player.destroy()
            batteryText = null
            Log.e(TAG, "Cannot display charging animation without overlay permission", e)
            Toast.makeText(context, "Allow Zipper Lock to display over other apps.", Toast.LENGTH_LONG).show()
            return
        } catch (e: WindowManager.BadTokenException) {
            player.destroy()
            batteryText = null
            Log.e(TAG, "Android rejected the charging animation overlay", e)
            return
        }

        window = root
        manager = wm
        videoPlayer = player
        val shouldAutoDismiss = preview || !ChargeSettings.keepUntilTapped(context)
        if (shouldAutoDismiss) {
            val task = Runnable { hideOnMain() }
            dismissTask = task
            main.postDelayed(task, AUTO_DISMISS_MS)
        }
    }

    private fun hideOnMain() {
        dismissTask?.let(main::removeCallbacks)
        dismissTask = null
        val root = window ?: return
        window = null
        batteryText = null
        try {
            manager?.removeView(root)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Charging animation overlay was already detached", e)
        }
        videoPlayer?.destroy()
        videoPlayer = null
        manager = null
    }

    private fun currentBatteryLevel(context: Context): Int {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        return manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
