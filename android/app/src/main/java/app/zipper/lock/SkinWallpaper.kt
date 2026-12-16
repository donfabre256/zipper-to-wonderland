package app.zipper.lock

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a photo skin should go when it is set as the phone wallpaper. */
enum class WallpaperTarget { HOME, LOCK, BOTH }

internal const val LIVE_WALLPAPER_PREFS = "live_wallpaper"
internal const val LIVE_WALLPAPER_SOURCE = "source"

/** Sets a photo skin's artwork as the phone's home and/or lock screen wallpaper. Returns null on success, or an error message. */
internal suspend fun setPhotoWallpaper(context: Context, skin: PhotoSkin, target: WallpaperTarget): String? = withContext(Dispatchers.IO) {
    try {
        val app = context.applicationContext
        val request = ImageRequest.Builder(app).data(skinModel(app, skin.cover)).allowHardware(false).build()
        val result = ImageLoader(app).execute(request) as? SuccessResult ?: return@withContext "Could not load this skin's picture."
        val bitmap: Bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext "Could not read this skin's picture."
        val flags = when (target) {
            WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
            WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
            WallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        }
        WallpaperManager.getInstance(app).setBitmap(bitmap, null, true, flags)
        null
    } catch (error: Exception) {
        error.message ?: "Could not set the wallpaper."
    }
}

/** Saves the video skin for the live wallpaper and opens Android's live wallpaper preview so the user can apply it. */
internal fun openVideoWallpaper(activity: Activity, skin: PhotoSkin): String? {
    val video = skin.video ?: return "This skin has no video."
    activity.getSharedPreferences(LIVE_WALLPAPER_PREFS, Context.MODE_PRIVATE)
        .edit().putString(LIVE_WALLPAPER_SOURCE, video).commit()
    VideoWallpaperService.reloadAll()
    val component = ComponentName(activity, VideoWallpaperService::class.java)
    val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
    return try {
        activity.startActivity(direct)
        null
    } catch (_: Exception) {
        try {
            // Some phones only offer the general live wallpaper list; pick "Zipper Lock video skin" there.
            activity.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            "Pick \"Zipper Lock video skin\" from the list."
        } catch (_: Exception) {
            "This phone does not support live wallpapers."
        }
    }
}
