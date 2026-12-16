package app.zipper.lock

import android.content.Context
import android.media.MediaPlayer
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/** Live wallpaper that plays the chosen video skin (or the user's own videos) on a silent loop. */
class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    companion object {
        private val engines = mutableSetOf<VideoEngine>()

        /** Called when a new video skin is chosen so running wallpapers switch to it. */
        fun reloadAll() {
            synchronized(engines) { engines.toList() }.forEach { it.reload() }
        }
    }

    inner class VideoEngine : Engine() {
        private var player: MediaPlayer? = null
        private var holder: SurfaceHolder? = null
        private var playlist: List<String> = emptyList()
        private var index = 0
        private var visible = false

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
            val media = player ?: return
            try {
                if (isVisible) media.start() else if (media.isPlaying) media.pause()
            } catch (_: Exception) { }
        }

        override fun onSurfaceDestroyed(surfaceHolder: SurfaceHolder) {
            release()
            holder = null
            super.onSurfaceDestroyed(surfaceHolder)
        }

        override fun onDestroy() {
            synchronized(engines) { engines -= this }
            release()
            super.onDestroy()
        }

        fun reload() {
            val source = applicationContext.getSharedPreferences(LIVE_WALLPAPER_PREFS, Context.MODE_PRIVATE)
                .getString(LIVE_WALLPAPER_SOURCE, null) ?: VIDEO_SKINS.first().video ?: return
            playlist = source.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            index = 0
            play()
        }

        private fun play() {
            val surface = holder?.surface ?: return
            if (playlist.isEmpty()) return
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
                    try { it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING) } catch (_: Exception) { }
                    if (visible || isPreview) it.start()
                }
                media.setOnCompletionListener {
                    if (playlist.size > 1) { index = (index + 1) % playlist.size; play() }
                }
                media.setOnErrorListener { _, _, _ ->
                    if (playlist.size > 1) { index = (index + 1) % playlist.size; play() }
                    true
                }
                media.prepareAsync()
            } catch (_: Exception) {
                release()
            }
        }

        private fun release() {
            player?.let { media ->
                try { media.reset() } catch (_: Exception) { }
                media.release()
            }
            player = null
        }
    }
}
