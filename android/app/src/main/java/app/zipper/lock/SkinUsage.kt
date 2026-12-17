package app.zipper.lock

import android.content.Context

/** Where the chosen skin is used: on the zipper lock, as the phone wallpaper, or both. */
enum class SkinUsage(val title: String, val description: String) {
    ZIPPER_ONLY("Zipper only", "The skin shows on the zipper lock. Your phone wallpaper stays as it is."),
    WALLPAPER_ONLY("Wallpaper only", "The skin becomes your phone wallpaper. The zipper lock does not appear when you press power."),
    BOTH("Zipper and wallpaper", "The skin shows on the zipper lock and as your phone wallpaper.");

    val usesZipper get() = this != WALLPAPER_ONLY
    val usesWallpaper get() = this != ZIPPER_ONLY

    companion object {
        private const val PREFS = "skin_usage"
        private const val KEY = "usage"

        fun get(context: Context): SkinUsage {
            val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            return values().firstOrNull { it.name == saved } ?: ZIPPER_ONLY
        }

        fun set(context: Context, usage: SkinUsage) {
            // commit() so the choice is on disk at once, even if the app is closed right after.
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, usage.name).commit()
        }
    }
}
