package app.zipper.lock

import android.content.Context

enum class LockMode {
    WAKE_TO_ZIPPER,
    VERIFY_BEFORE_UNZIP,
    ALWAYS_ON,
}

/** Persists the power-button and authentication behavior chosen in the lock-screen settings. */
object LockSettings {
    private const val PREFS = "lock_settings"
    private const val MODE = "mode"

    fun mode(context: Context): LockMode {
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(MODE, LockMode.WAKE_TO_ZIPPER.name)
        return LockMode.values().firstOrNull { it.name == saved } ?: LockMode.WAKE_TO_ZIPPER
    }

    fun setMode(context: Context, mode: LockMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(MODE, mode.name).apply()
    }
}
