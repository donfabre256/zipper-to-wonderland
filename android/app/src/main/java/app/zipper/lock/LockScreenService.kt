package app.zipper.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Listens for the power button (screen off) and shows the zipper lock over everything. */
class LockScreenService : Service() {
    companion object {
        private const val PREFS = "lock_cycle"
        private const val ARMED = "armed_for_next_screen_on"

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

        private fun launchZipper(context: Context) {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    SkinImageCache.preloadSelected(context)
                    if (LockSettings.mode(context) == LockMode.ALWAYS_ON) {
                        // The activity turns the display back on immediately and keeps it awake.
                        // Disarm screen-on so that its own wake broadcast cannot launch a duplicate.
                        releaseUntilNextScreenOff(context)
                        launchZipper(context)
                    } else {
                        // Prepare artwork without waking the display or launching a background activity.
                        armForNextWake(context)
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
            nm.createNotificationChannel(NotificationChannel("lock", "Zipper Lock", NotificationManager.IMPORTANCE_MIN))
        }
        val n: Notification = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, "lock") else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle("Zipper Lock is active")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(screenReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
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
