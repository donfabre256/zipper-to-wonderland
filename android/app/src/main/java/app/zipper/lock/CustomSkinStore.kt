package app.zipper.lock

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import android.graphics.drawable.BitmapDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Up to five gallery videos play one after another and loop forever. */
const val MAX_LOOP_VIDEOS = 5

/** User media stays on the phone; copies survive picker permission changes and restarts. */
internal class CustomSkinStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("custom_skins", Context.MODE_PRIVATE)

    fun skin(video: Boolean): PhotoSkin? {
        val id = if (video) "custom-video" else "custom-photo"
        val directory = prefs.getString(id, null)?.let { File(context.filesDir, "custom_skins/$it") } ?: return null
        val cover = File(directory, "cover.jpg")
        val preview = File(directory, "preview.jpg")
        val movies = (listOf(File(directory, "video")) + (0 until MAX_LOOP_VIDEOS).map { File(directory, "video$it") })
            .filter { it.isFile }
        if (!cover.isFile || !preview.isFile || (video && movies.isEmpty())) return null
        val count = movies.size
        return PhotoSkin(
            id, if (video) (if (count > 1) "My $count videos" else "My live video") else "My photo",
            cover.toURI().toString(), preview.toURI().toString(),
            "res:classic_cursed_pull", "res:classic_gold_tooth",
            classic = true, video = if (video) movies.joinToString("\n") { it.absolutePath } else null,
        )
    }

    fun catalog(): List<PhotoSkin> = PHOTO_SKINS + VIDEO_SKINS + listOfNotNull(skin(false), skin(true))

    suspend fun savePickedMedia(uri: Uri, video: Boolean): PhotoSkin = savePickedMedia(listOf(uri), video)

    /** Videos: up to five picked clips are copied and looped in order. Photos use the first item. */
    suspend fun savePickedMedia(uris: List<Uri>, video: Boolean): PhotoSkin = withContext(Dispatchers.IO) {
        val picked = uris.distinct().take(if (video) MAX_LOOP_VIDEOS else 1)
        check(picked.isNotEmpty()) { "Nothing was picked" }
        val uri = picked.first()
        val token = UUID.randomUUID().toString()
        val directory = File(context.filesDir, "custom_skins/$token")
        check(directory.mkdirs()) { "Not enough space to save this skin" }
        val id = if (video) "custom-video" else "custom-photo"
        var poster: Bitmap? = null
        try {
            val cover = if (video) {
                picked.forEachIndexed { index, item ->
                    val target = File(directory, "video$index")
                    val input = context.contentResolver.openInputStream(item)
                        ?: error("This video cannot be opened")
                    input.use { from -> target.outputStream().use { to -> from.copyTo(to) } }
                }
                val movie = File(directory, "video0")
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(movie.absolutePath)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1080, 1920)
                    } else retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally { retriever.release() }
            } else {
                val loader = ImageLoader(context)
                try {
                    val result = loader.execute(ImageRequest.Builder(context).data(uri)
                        .size(1080, 1920).allowHardware(false).build()) as? SuccessResult
                    (result?.drawable as? BitmapDrawable)?.bitmap
                } finally { loader.shutdown() }
            } ?: error(if (video) "This video format cannot be played" else "This photo cannot be opened")
            poster = cover
            val factor = minOf(1f, 1080f / cover.width, 1920f / cover.height)
            val scaled = Bitmap.createScaledBitmap(cover, (cover.width * factor).toInt().coerceAtLeast(1),
                (cover.height * factor).toInt().coerceAtLeast(1), true)
            try {
                File(directory, "cover.jpg").outputStream().use { check(scaled.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
                val previewScale = minOf(1f, 240f / scaled.width, 360f / scaled.height)
                val preview = Bitmap.createScaledBitmap(scaled, (scaled.width * previewScale).toInt().coerceAtLeast(1),
                    (scaled.height * previewScale).toInt().coerceAtLeast(1), true)
                try {
                    File(directory, "preview.jpg").outputStream().use { check(preview.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
                } finally { if (preview !== scaled) preview.recycle() }
            } finally { if (scaled !== cover) scaled.recycle() }
            val old = prefs.getString(id, null)
            check(prefs.edit().putString(id, token).commit()) { "Could not save this skin" }
            if (old != null) File(context.filesDir, "custom_skins/$old").deleteRecursively()
            skin(video) ?: error("Could not load the saved skin")
        } catch (error: Exception) {
            directory.deleteRecursively()
            throw error
        } finally { poster?.recycle() }
    }
}

/** Stable access positions: uploading never accidentally makes a custom skin the free first skin. */
internal fun skinAccessIndex(skin: PhotoSkin): Int = when (skin.id) {
    "custom-photo" -> PHOTO_SKINS.size
    "custom-video" -> PHOTO_SKINS.size + 1
    else -> PHOTO_SKINS.indexOfFirst { it.id == skin.id }.takeIf { it >= 0 }
        ?: VIDEO_SKINS.indexOfFirst { it.id == skin.id }.takeIf { it >= 0 }?.let { PHOTO_SKINS.size + 2 + it }
        ?: -1
}
