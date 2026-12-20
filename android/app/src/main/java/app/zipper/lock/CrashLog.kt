package app.zipper.lock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log

/**
 * Saves the error when the app crashes, so the next launch can offer to email it to support.
 * Holds only the error text, phone model and Android version; no personal data.
 */
object CrashLog {
    private const val PREFS = "crash_log"
    private const val KEY = "last_crash"
    private const val SUPPORT = "makulafabre@gmail.com"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Recorder) return
        Thread.setDefaultUncaughtExceptionHandler(Recorder(app, previous))
    }

    fun pending(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    fun emailIntent(report: String): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT))
            .putExtra(Intent.EXTRA_SUBJECT, "Zipper Lock crash report")
            .putExtra(Intent.EXTRA_TEXT, report)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private class Recorder(
        private val app: Context,
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            try {
                val report = "Phone: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                    "App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                    "Thread: ${thread.name}\n\n" + Log.getStackTraceString(error).take(6000)
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, report).commit()
            } catch (_: Throwable) { }
            previous?.uncaughtException(thread, error)
        }
    }
}
