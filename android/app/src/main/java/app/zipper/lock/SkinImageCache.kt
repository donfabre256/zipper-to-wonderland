package app.zipper.lock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SkinHardware(
    val cover: ImageBitmap,
    val tooth: ImageBitmap,
    val pull: ImageBitmap,
    val toothShadow: ImageBitmap,
    val pullShadow: ImageBitmap,
)

/**
 * A process-wide three-skin cache shared by the activity and screen-off service.
 * Artwork is bundled, decoded once, and reused when the same warm activity returns.
 */
internal object SkinImageCache {
    private val cache = LruCache<String, SkinHardware>(3)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sharedLoader: ImageLoader? = null

    private fun loader(context: Context): ImageLoader = sharedLoader ?: synchronized(this) {
        sharedLoader ?: ImageLoader.Builder(context.applicationContext).build().also { sharedLoader = it }
    }

    private suspend fun bitmap(context: Context, source: String): ImageBitmap? {
        val request = ImageRequest.Builder(context.applicationContext)
            .data(skinModel(context.applicationContext, source))
            .allowHardware(false)
            .build()
        val result = loader(context).execute(request) as? SuccessResult ?: return null
        return (result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }

    private fun shadow(source: ImageBitmap): ImageBitmap {
        val original = source.asAndroidBitmap()
        val output = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = PorterDuffColorFilter(android.graphics.Color.BLACK, PorterDuff.Mode.SRC_IN)
        }
        android.graphics.Canvas(output).drawBitmap(original, 0f, 0f, paint)
        return output.asImageBitmap()
    }

    suspend fun get(context: Context, skin: PhotoSkin): SkinHardware? {
        cache.get(skin.cover)?.let { return it }
        return mutex.withLock {
            cache.get(skin.cover)?.let { return@withLock it }
            val loaded = coroutineScope {
                val cover = async { bitmap(context, skin.cover) }
                val tooth = async { bitmap(context, skin.tooth) }
                val pull = async { bitmap(context, skin.pull) }
                val c = cover.await()
                val t = tooth.await()
                val p = pull.await()
                if (c == null || t == null || p == null) null
                else SkinHardware(c, t, p, shadow(t), shadow(p))
            }
            if (loaded != null) cache.put(skin.cover, loaded)
            loaded
        }
    }

    /** Decode on the IO thread while the display is off; never launch UI from this method. */
    fun preloadSelected(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val access = SkinAccess(app)
            val selected = CustomSkinStore(app).catalog().firstOrNull {
                it.id == access.selected && access.isUnlocked(skinAccessIndex(it), it.id)
            } ?: PHOTO_SKINS.first()
            get(app, selected)
        }
    }
}
