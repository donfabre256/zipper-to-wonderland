

package app.zipper.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings

/**
 * Listens for the power button (screen off) and shows the zipper lock over everything.
 * Works with "Display over other apps", and without it (Android Go) via a full-screen notification.
 */
class LockScreenService : Service() {
    companion object {
        private const val PREFS = "lock_cycle"
        private const val ARMED = "armed_for_next_screen_on"
        private const val CHANNEL = "lock_controls"

        private fun preferences(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** A screen-off is the only event that arms another automatic zipper launch. */
        private fun armForNextWake(context: Context) {
            preferences(context).edit().putBoolean(ARMED, true).apply()
        }

        /** Unzipping, Back, and keyguard handover all prevent an immediate relock. */
        fun releaseUntilNextScreenOff(context: Context) {
            preferences(context).edit().putBoolean(ARMED, false).apply()
        }

        /** Consume duplicate screen-on broadcasts so only one activity launch can occur. */
        private fun consumeWake(context: Context): Boolean {
            val prefs = preferences(context)
            if (!prefs.getBoolean(ARMED, false)) return false
            return prefs.edit().putBoolean(ARMED, false).commit()
        }

        const val ACTION_LOCK_NOW = "app.zipper.lock.LOCK_NOW"
        const val EXTRA_SCREEN_OFF = "screen_off_prelaunch"

        // New channel id: Android never lets an app raise the importance of an existing channel,
        // so a fresh one makes sure every phone gets the HIGH, pop-on-screen version.
        private const val WAKE_CHANNEL = "lock_wake_v2"
        private const val OLD_WAKE_CHANNEL = "lock_wake"
        private const val WAKE_NOTICE_ID = 2

        /**
         * Android 10+ only lets a background app open a screen if it may "display over other apps".
         * Android Go phones (ZTE Blade A36 and other low-memory phones) switch that option off
         * completely, so there the zipper is opened through a full-screen notification instead,
         * the same way alarm clock apps show over the lock screen.
         */
        fun canOpenDirectly(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context)

        /**
         * Android 13+: open without the app-icon launch screen (plain colour only). The icon launch
         * screen is kept for when the person taps the app icon themselves.
         */
        fun noIconOptions(): android.os.Bundle? =
            if (Build.VERSION.SDK_INT >= 33) android.app.ActivityOptions.makeBasic()
                .setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR).toBundle()
            else null

        private fun launchZipper(context: Context, screenOff: Boolean = false) {
            if (canOpenDirectly(context)) {
                try {
                    context.startActivity(zipperIntent(context, screenOff), noIconOptions())
                    return
                } catch (_: Exception) { }
            }
            showWakeNotice(context, screenOff)
        }

        private fun zipperIntent(context: Context, screenOff: Boolean) =
            Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION
            ).putExtra(EXTRA_SCREEN_OFF, screenOff)

        private fun createWakeChannel(nm: NotificationManager) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try { nm.deleteNotificationChannel(OLD_WAKE_CHANNEL) } catch (_: Exception) { }
            // HIGH so the system opens the zipper, but silent: no sound, no buzz, no badge.
            nm.createNotificationChannel(
                NotificationChannel(WAKE_CHANNEL, "Zipper Lock screen", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Opens the zipper when the screen turns off. Keep this on."
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                    // Only takes effect if the user lets the app through Do Not Disturb.
                    setBypassDnd(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }

        private fun showWakeNotice(context: Context, screenOff: Boolean) {
            try {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                createWakeChannel(nm)
                // Remove the previous one first: Android only fires the full-screen launch for a
                // NEW notification, so reusing one that is still showing would not open the zipper.
                nm.cancel(WAKE_NOTICE_ID)
                val open = PendingIntent.getActivity(
                    context, 13, zipperIntent(context, screenOff),
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE, noIconOptions(),
                )
                @Suppress("DEPRECATION")
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, WAKE_CHANNEL)
                    else Notification.Builder(context).setPriority(Notification.PRIORITY_MAX).setSound(null).setVibrate(null)
                val n = builder
                    .setSmallIcon(R.drawable.ic_stat_zipper)
                    .setContentTitle("Zipper Lock")
                    .setContentText("Drag the zipper down to unlock")
                    // Alarm category: phone makers (ZTE, Xiaomi, Tecno...) are far less likely to
                    // turn an alarm's full-screen launch into a plain pop-up.
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setShowWhen(false)
                    .setContentIntent(open)
                    .setFullScreenIntent(open, true)
                    .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setTimeoutAfter(60_000) }
                    .build()
                nm.notify(WAKE_NOTICE_ID, n)
            } catch (_: Exception) { }
        }

        private fun isCharging(context: Context): Boolean = try {
            val b = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            (sticky?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0 || b.isCharging
        } catch (_: Exception) { false }

        /**
         * Shows the full-screen charging animation on its own, above the zipper and above any app.
         * Opened straight after the zipper (same moment), so the charging animation is what you see,
         * not the zipper teeth. The zipper only appears after the animation closes.
         */
        fun showCharging(context: Context) {
            if (!ChargingActivity.enabled(context)) return
            val app = context.applicationContext
            if (!isCharging(app)) return
            if (canOpenDirectly(app)) {
                try { app.startActivity(ChargingActivity.intent(app), noIconOptions()); return } catch (_: Exception) { }
            }
            showChargingNotice(app)
        }

        /** Phones without "Display over other apps" (Android Go): open it through a full-screen notification. */
        private fun showChargingNotice(context: Context) {
            try {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                createWakeChannel(nm)
                nm.cancel(ChargingActivity.NOTICE_ID)
                val open = PendingIntent.getActivity(
                    context, 14, ChargingActivity.intent(context),
                    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE, noIconOptions(),
                )
                @Suppress("DEPRECATION")
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, WAKE_CHANNEL)
                    else Notification.Builder(context).setPriority(Notification.PRIORITY_MAX).setSound(null).setVibrate(null)
                val n = builder
                    .setSmallIcon(R.drawable.ic_stat_zipper)
                    .setContentTitle("Charging")
                    .setContentText("Tap to see the charging animation")
                    .setCategory(Notification.CATEGORY_ALARM)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setShowWhen(false)
                    .setContentIntent(open)
                    .setFullScreenIntent(open, true)
                    .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setTimeoutAfter(30_000) }
                    .build()
                nm.notify(ChargingActivity.NOTICE_ID, n)
            } catch (_: Exception) { }
        }

        /** Called by the zipper once it is on screen, so the helper notification never lingers. */
        fun clearWakeNotice(context: Context) {
            try { context.getSystemService(NotificationManager::class.java)?.cancel(WAKE_NOTICE_ID) } catch (_: Exception) { }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Charging animation: plugging in (in any app) or pressing power while charging.
            if (intent.action == Intent.ACTION_POWER_CONNECTED) {
                // Android reports "charging" a moment after the plug-in broadcast.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ showCharging(context) }, 150L)
                return
            }
            // "Wallpaper only": the skin is just the phone wallpaper, so never show the zipper lock.
            if (!SkinUsage.get(context).usesZipper) {
                releaseUntilNextScreenOff(context)
                if (intent.action == Intent.ACTION_SCREEN_ON) showCharging(context)
                return
            }
            // Zipper first, charging animation straight after it, so the animation is on top.
            try { handleZipper(context, intent) } finally {
                if (intent.action == Intent.ACTION_SCREEN_ON) showCharging(context)
            }
        }

        private fun handleZipper(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    SkinImageCache.preloadSelected(context)
                    if (LockSettings.mode(context) == LockMode.ALWAYS_ON) {
                        // The activity turns the display back on immediately and keeps it awake.
                        // Disarm screen-on so that its own wake broadcast cannot launch a duplicate.
                        releaseUntilNextScreenOff(context)
                        launchZipper(context)
                    } else {
                        // Put the closed zipper on top while the display is off, so the very next
                        // power press already shows it. The screen-on launch stays as a backup.
                        armForNextWake(context)
                        launchZipper(context, screenOff = true)
                        // While charging, the charging animation waits on top of the zipper, so the
                        // next power press shows the animation first, never the zipper teeth.
                        showCharging(context)
                    }
                }
                Intent.ACTION_SCREEN_ON -> if (consumeWake(context)) launchZipper(context)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.deleteNotificationChannel("lock")
            // LOW (not MIN) so the Lock button is visible in the notification shade.
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Zipper Lock", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }
        val lockIntent = PendingIntent.getActivity(
            this, 11,
            Intent(this, MainActivity::class.java).setAction(ACTION_LOCK_NOW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val lockAction = Notification.Action.Builder(Icon.createWithResource(this, R.mipmap.ic_launcher), "Lock", lockIntent).build()
        @Suppress("DEPRECATION")
        val n: Notification = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else Notification.Builder(this).setPriority(Notification.PRIORITY_LOW))
            .setContentTitle("Zipper Lock is active")
            .setContentText("Tap Lock to zip the screen now")
            .setSmallIcon(R.drawable.ic_stat_zipper)
            .setOngoing(true)
            .setContentIntent(lockIntent)
            .addAction(lockAction)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_POWER_CONNECTED) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    /** Swiping the app away from Recents must not switch the lock off: start the listener again. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val again = Intent(this, LockScreenService::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val restart = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) PendingIntent.getForegroundService(this, 12, again, flags)
            else PendingIntent.getService(this, 12, again, flags)
        val alarms = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        try {
            alarms.set(android.app.AlarmManager.ELAPSED_REALTIME, android.os.SystemClock.elapsedRealtime() + 1000, restart)
        } catch (_: Exception) { }
    }
    override fun onDestroy() { unregisterReceiver(screenReceiver); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}

/** Restarts the lock listener after the phone reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val i = Intent(context, LockScreenService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
    }
}

