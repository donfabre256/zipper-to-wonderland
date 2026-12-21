package app.zipper.lock

import android.content.Context

const val FREE_SKIN_COUNT = 1
const val UNLOCK_DURATION_MS = 24L * 60 * 60 * 1000
const val CUSTOM_SKIN_ADS = 2
const val VIDEO_SKIN_ADS = 2

/** First skin free, others unlocked 24h per rewarded ad. Gallery skins and built-in video skins need two ads. Premium unlocks all. */
class SkinAccess(context: Context) {
    private val prefs = context.getSharedPreferences("skin_access", Context.MODE_PRIVATE)
    var premium = false
    fun isUnlocked(index: Int, id: String, now: Long = System.currentTimeMillis()) =
        premium || (index >= 0 && (index < FREE_SKIN_COUNT || prefs.getLong(id, 0L) > now))
    fun remainingMs(id: String, now: Long = System.currentTimeMillis()) = (prefs.getLong(id, 0L) - now).coerceAtLeast(0)
    fun grant(id: String, now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(id, now + UNLOCK_DURATION_MS).putInt("ads_$id", 0).apply()
    }
    fun adsNeeded(id: String) = when {
        id.startsWith("custom-") -> CUSTOM_SKIN_ADS
        id.startsWith("video-") -> VIDEO_SKIN_ADS
        else -> 1
    }
    fun adsWatched(id: String) = prefs.getInt("ads_$id", 0)
    /** Records one finished ad; returns true when the skin is now unlocked. */
    fun recordAd(id: String): Boolean {
        val watched = adsWatched(id) + 1
        if (watched >= adsNeeded(id)) { grant(id); return true }
        prefs.edit().putInt("ads_$id", watched).apply()
        return false
    }
    var selected: String?
        get() = prefs.getString("selected", null)
        // commit(): written to storage immediately, so the choice survives a crash or sudden close.
        set(v) { prefs.edit().putString("selected", v).commit() }
    /** Called while the subscription is confirmed active. */
    fun rememberPremium(now: Long = System.currentTimeMillis()) {
        if (now - prefs.getLong("premium_seen", 0L) > 60_000L) prefs.edit().putLong("premium_seen", now).apply()
    }
    /** Premium seen in the last 3 days: used only until the live subscription check finishes. */
    fun recentlyPremium(now: Long = System.currentTimeMillis()) = now - prefs.getLong("premium_seen", 0L) < 3L * UNLOCK_DURATION_MS
    var hideText: Boolean
        get() = prefs.getBoolean("hide_text", false)
        set(v) { prefs.edit().putBoolean("hide_text", v).apply() }
}
