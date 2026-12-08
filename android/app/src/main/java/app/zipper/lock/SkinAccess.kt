package app.zipper.lock

import android.content.Context

const val FREE_SKIN_COUNT = 1
const val UNLOCK_DURATION_MS = 24L * 60 * 60 * 1000

/** Mirrors src/lib/skin-access.ts: first skin free, others unlocked 24h per rewarded ad. */
class SkinAccess(context: Context) {
    private val prefs = context.getSharedPreferences("skin_access", Context.MODE_PRIVATE)
    fun isUnlocked(index: Int, id: String, now: Long = System.currentTimeMillis()) =
        index >= 0 && (index < FREE_SKIN_COUNT || prefs.getLong(id, 0L) > now)
    fun remainingMs(id: String, now: Long = System.currentTimeMillis()) = (prefs.getLong(id, 0L) - now).coerceAtLeast(0)
    fun grant(id: String, now: Long = System.currentTimeMillis()) { prefs.edit().putLong(id, now + UNLOCK_DURATION_MS).apply() }
    var selected: String?
        get() = prefs.getString("selected", null)
        set(v) { prefs.edit().putString("selected", v).apply() }
}
