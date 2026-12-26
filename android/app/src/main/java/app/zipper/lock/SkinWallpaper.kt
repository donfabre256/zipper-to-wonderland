

package app.zipper.lock

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a photo skin should go when it is set as the phone wallpaper. */
enum class WallpaperTarget { HOME, LOCK, BOTH }

internal const val LIVE_WALLPAPER_PREFS = "live_wallpaper"
internal const val LIVE_WALLPAPER_SOURCE = "source"

/** Android Go phones (e.g. ZTE Blade A36) have no moving (live) wallpapers at all. */
internal fun supportsLiveWallpaper(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER)

/**
 * Sets a photo skin's artwork as the phone's home and/or lock screen wallpaper.
 * Returns null on success, or an error message.
 *
 * Low-memory phones: the picture is loaded at screen size (not full size), any picture type is
 * accepted, and if the phone refuses separate home/lock wallpapers it falls back to the plain
 * "set wallpaper" call that every Android phone supports.
 */
internal suspend fun setPhotoWallpaper(context: Context, skin: PhotoSkin, target: WallpaperTarget): String? = withContext(Dispatchers.IO) {
    var bitmap: Bitmap? = null
    try {
        val app = context.applicationContext
        val wm = WallpaperManager.getInstance(app)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !wm.isWallpaperSupported) return@withContext "This phone does not allow apps to change the wallpaper."
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !wm.isSetWallpaperAllowed) return@withContext "Changing the wallpaper is blocked on this phone."

        val metrics = app.resources.displayMetrics
        val w = metrics.widthPixels.coerceIn(480, 1440)
        val h = metrics.heightPixels.coerceIn(800, 3200)
        val request = ImageRequest.Builder(app)
            .data(skinModel(app, skin.cover))
            .allowHardware(false)
            .size(Size(w, h))
            .build()
        val result = ImageLoader(app).execute(request) as? SuccessResult ?: return@withContext "Could not load this skin's picture."
        bitmap = result.drawable.toBitmap(config = Bitmap.Config.ARGB_8888)

        val flags = when (target) {
            WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
            WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
            WallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        }
        // setBitmap returns 0 (instead of throwing) when the phone ignores a home/lock choice.
        val id = try { wm.setBitmap(bitmap, null, true, flags) } catch (_: Exception) { 0 }
        if (id == 0) {
            wm.setBitmap(bitmap) // Basic call: works on every phone, sets the main wallpaper.
            if (target == WallpaperTarget.LOCK) return@withContext "This phone only lets apps set the home screen wallpaper, so it was set there."
        }
        null
    } catch (_: OutOfMemoryError) {
        "Not enough free memory. Close some apps and try again."
    } catch (error: Exception) {
        error.message ?: "Could not set the wallpaper."
    }
}

/**
 * Saves the video skin for the live wallpaper and opens Android's live wallpaper preview so the user can apply it.
 * Phones without moving wallpapers (Android Go) get the skin's still picture set right away instead.
 */
internal fun openVideoWallpaper(activity: Activity, skin: PhotoSkin): String? {
    if (!supportsLiveWallpaper(activity)) {
        val app = activity.applicationContext
        val owner = activity as? ComponentActivity ?: return "This phone does not support moving wallpapers. Use the still picture instead."
        Toast.makeText(app, "This phone can't play moving wallpapers. Setting the still picture…", Toast.LENGTH_SHORT).show()
        owner.lifecycleScope.launch {
            val error = setPhotoWallpaper(app, skin, WallpaperTarget.BOTH)
            Toast.makeText(app, error ?: "Wallpaper set to ${skin.name} (still picture)", Toast.LENGTH_LONG).show()
        }
        return null
    }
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

