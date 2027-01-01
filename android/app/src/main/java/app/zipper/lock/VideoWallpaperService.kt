package app.zipper.lock

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/** Live wallpaper that plays the chosen video skin (or the user's own videos) on a silent loop. */
class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    companion object {
        private val engines = mutableSetOf<VideoEngine>()
        private val main = Handler(Looper.getMainLooper())

        /** True while the zipper lock screen is playing its own video, so the phone's decoder isn't shared. */
        @Volatile var heldByLockScreen = false
            private set

        /** Called when a new video skin is chosen so running wallpapers switch to it. */
        fun reloadAll() {
            main.post { synchronized(engines) { engines.toList() }.forEach { it.reload() } }
        }

        /** The lock screen calls this when its video starts/stops, freeing the video decoder for it. */
        fun holdForLockScreen(hold: Boolean) {
            main.post {
                if (heldByLockScreen == hold) return@post
                heldByLockScreen = hold
                synchronized(engines) { engines.toList() }.forEach { it.syncPlayback() }
            }
        }
    }

    inner class VideoEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private var player: MediaPlayer? = null
        private var holder: SurfaceHolder? = null
        private var playlist: List<String> = emptyList()
        private var index = 0
        private var visible = false
        private var prepared = false
        private var retries = 0
        private val retryRunnable = Runnable { if (shouldPlay()) play() }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            synchronized(engines) { engines += this }
        }

        override fun onSurfaceCreated(surfaceHolder: SurfaceHolder) {
            super.onSurfaceCreated(surfaceHolder)
            holder = surfaceHolder
            reload()
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            syncPlayback()
        }

        private fun shouldPlay() = holder != null && (visible || isPreview) && !heldByLockScreen

        /** Plays when visible, and fully releases the decoder when hidden so it can't get stuck. */
        fun syncPlayback() {
            if (shouldPlay()) {
                val media = player
                when {
                    media == null -> play()
                    prepared -> try { if (!media.isPlaying) media.start() } catch (_: Exception) { retry() }
                    // still preparing: onPrepared will start it
                }
            } else {
                handler.removeCallbacks(retryRunnable)
                release()
            }
        }

        override fun onSurfaceDestroyed(surfaceHolder: SurfaceHolder) {
            handler.removeCallbacks(retryRunnable)
            release()
            holder = null
            super.onSurfaceDestroyed(surfaceHolder)
        }

        override fun onDestroy() {
            synchronized(engines) { engines -= this }
            handler.removeCallbacks(retryRunnable)
            release()
            super.onDestroy()
        }

        fun reload() {
            val source = applicationContext.getSharedPreferences(LIVE_WALLPAPER_PREFS, Context.MODE_PRIVATE)
                .getString(LIVE_WALLPAPER_SOURCE, null) ?: VIDEO_SKINS.first().video ?: return
            // Skip built-in videos that were removed from the app (an old saved choice would otherwise loop on errors).
            playlist = source.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.filter { path ->
                !path.startsWith("raw:") || resources.getIdentifier(path.removePrefix("raw:"), "raw", packageName) != 0
            }.ifEmpty { listOfNotNull(VIDEO_SKINS.first().video) }
            index = 0
            retries = 0
            release()
            if (shouldPlay()) play()
        }

        /** A decoder error used to leave a frozen frame forever. Now it rebuilds the player and tries again. */
        private fun retry() {
            release()
            if (playlist.size > 1) index = (index + 1) % playlist.size
            retries++
            val delay = if (retries <= 3) 400L else 3000L
            handler.removeCallbacks(retryRunnable)
            handler.postDelayed(retryRunnable, delay)
        }

        private fun play() {
            val surface = holder?.surface ?: return
            if (playlist.isEmpty() || !surface.isValid) return
            release()
            val media = MediaPlayer()
            player = media
            try {
                val path = playlist[index % playlist.size]
                if (path.startsWith("raw:")) {
                    val id = resources.getIdentifier(path.removePrefix("raw:"), "raw", packageName)
                    resources.openRawResourceFd(id).use { media.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                } else media.setDataSource(path)
                media.setSurface(surface)
                media.setVolume(0f, 0f)
                media.isLooping = playlist.size <= 1
                media.setOnPreparedListener {
                    if (player !== it) return@setOnPreparedListener
                    prepared = true
                    try { it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING) } catch (_: Exception) { }
                    if (shouldPlay()) try { it.start() } catch (_: Exception) { retry() }
                }
                media.setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) retries = 0
                    false
                }
                media.setOnCompletionListener {
                    if (playlist.size > 1) { index = (index + 1) % playlist.size; play() }
                    else if (shouldPlay()) try { it.seekTo(0); it.start() } catch (_: Exception) { retry() }
                }
                media.setOnErrorListener { mp, _, _ ->
                    if (player === mp) retry()
                    true
                }
                media.prepareAsync()
            } catch (_: Exception) {
                retry()
            }
        }

        private fun release() {
            prepared = false
            player?.let { media ->
                player = null
                try { media.reset() } catch (_: Exception) { }
                try { media.release() } catch (_: Exception) { }
            }
        }
    }
}
