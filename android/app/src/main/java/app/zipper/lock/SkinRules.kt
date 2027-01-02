package app.zipper.lock

/** Gallery skins and built-in video skins need two completed ads; photo skins need one. */
fun requiredSkinRewards(id: String): Int =
    if (id == "custom-photo" || id == "custom-video" || id.startsWith("video-")) 2 else 1
fun rewardCompletesUnlock(id: String, completed: Int): Boolean = completed >= requiredSkinRewards(id)
fun validPremiumExpiry(active: Boolean, expiresAt: Long, now: Long): Boolean = active && expiresAt > now

object PremiumAccess {
    private var expiresAt: Long = 0L
    fun active(now: Long = System.currentTimeMillis()) = expiresAt > now
    fun update(active: Boolean, expiry: Long) { expiresAt = if (active) expiry else 0L }
}
