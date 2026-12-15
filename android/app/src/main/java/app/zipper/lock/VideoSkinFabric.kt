package app.zipper.lock

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.pow

/** One native decoder, one texture, two clipped fabric panels; no frame-by-frame bitmap allocation. */
@Composable
internal fun VideoSkinFabric(
    source: String,
    progress: Float,
    pullY: Float,
    active: Boolean,
    modifier: Modifier,
    onFrame: (Boolean) -> Unit,
    onError: () -> Unit,
) {
    val owner = LocalLifecycleOwner.current
    val appContext = LocalContext.current.applicationContext
    val frameCallback by rememberUpdatedState(onFrame)
    val errorCallback by rememberUpdatedState(onError)
    val controller = remember(source) { VideoFabricPlayer(appContext, source, { frameCallback(it) }, { errorCallback() }) }
    val shape = GenericShape { size, _ ->
        val cx = size.width / 2f
        val bottom = pullY.coerceIn(0f, size.height)
        fun gap(y: Float): Float = if (y >= bottom) 0f else
            cx * progress.coerceIn(0f, 1f) * 1.25f * ((bottom - y) / bottom.coerceAtLeast(1f)).pow(0.85f)
        for (side in 0..1) {
            val edge = if (side == 0) 0f else size.width
            moveTo(edge, 0f)
            for (step in 0..24) {
                val y = bottom * step / 24
                lineTo(if (side == 0) cx - gap(y) else cx + gap(y), y)
            }
            lineTo(cx, size.height)
            lineTo(edge, size.height)
            close()
        }
    }
    DisposableEffect(controller, owner) {
        val observer = LifecycleEventObserver { _, _ ->
            controller.foreground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            controller.syncPlayback()
        }
        controller.foreground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }
    SideEffect { controller.active = active; controller.syncPlayback() }
    AndroidView(
        modifier = modifier.graphicsLayer { this.shape = shape; clip = true },
        factory = { context -> TextureView(context).apply { isOpaque = false; surfaceTextureListener = controller; controller.bind(this) } },
        update = { controller.bind(it) },
    )
}

private class VideoFabricPlayer(
    private val context: Context,
    private val source: String,
    private val onFrame: (Boolean) -> Unit,
    private val onError: () -> Unit,
) : TextureView.SurfaceTextureListener {
    var active = false
    var foreground = false
    private var prepared = false
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var texture: TextureView? = null
    /** One path per line; several clips play in order, then start again from the first. */
    private val playlist = source.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    private var index = 0
    private var failures = 0

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        release()
        val output = Surface(surfaceTexture)
        surface = output
        val media = MediaPlayer()
        player = media
        try {
            media.setSurface(output)
            media.setVolume(0f, 0f)
            media.setOnPreparedListener {
                prepared = true
                failures = 0
                crop()
                syncPlayback()
            }
            media.setOnCompletionListener { if (playlist.size > 1) playNext() }
            media.setOnVideoSizeChangedListener { _, _, _ -> crop() }
            media.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) onFrame(true)
                false
            }
            media.setOnErrorListener { _, _, _ ->
                if (playlist.size > 1 && ++failures < playlist.size) playNext() else { release(); onError() }
                true
            }
            load(media)
        } catch (_: Exception) { release(); onError() }
    }

    private fun load(media: MediaPlayer) {
        val path = playlist.getOrElse(index) { playlist.first() }
        if (path.startsWith("raw:")) {
            // Built-in skins are stored uncompressed in the APK and played straight from it.
            val id = context.resources.getIdentifier(path.removePrefix("raw:"), "raw", context.packageName)
            context.resources.openRawResourceFd(id).use { media.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        } else media.setDataSource(path)
        media.isLooping = playlist.size <= 1
        media.prepareAsync()
    }

    /** Switch to the next clip on the same decoder and surface (no new view, no flicker of the photo). */
    private fun playNext() {
        val media = player ?: return
        val output = surface ?: return
        index = (index + 1) % playlist.size
        prepared = false
        try {
            media.reset()
            media.setSurface(output)
            media.setVolume(0f, 0f)
            load(media)
        } catch (_: Exception) { release(); onError() }
    }

    fun bind(view: TextureView) {
        texture = view
        player?.setOnVideoSizeChangedListener { _, _, _ -> crop() }
        crop()
    }

    private fun crop() {
        if (!prepared) return
        val view = texture ?: return
        val media = player ?: return
        val vw = media.videoWidth.toFloat()
        val vh = media.videoHeight.toFloat()
        if (vw <= 0 || vh <= 0 || view.width <= 0 || view.height <= 0) return
        val scale = maxOf(view.width / vw, view.height / vh)
        view.setTransform(Matrix().apply {
            setScale(vw * scale / view.width, vh * scale / view.height, view.width / 2f, view.height / 2f)
        })
    }

    fun syncPlayback() {
        val media = player ?: return
        if (!prepared) return
        try {
            if (active && foreground) { if (!media.isPlaying) media.start() }
            else if (media.isPlaying) media.pause()
        } catch (_: IllegalStateException) { release(); onError() }
    }

    fun release() {
        prepared = false
        player?.release()
        player = null
        surface?.release()
        surface = null
        onFrame(false)
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) { crop() }
    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean { release(); return true }
    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) { }
}
