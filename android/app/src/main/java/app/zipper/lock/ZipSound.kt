package app.zipper.lock

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.random.Random

/** Metallic zipper tick generated in code: no sound file, works offline. */
object ZipSound {
    private const val RATE = 22050
    private var track: AudioTrack? = null
    private var lastPlay = 0L

    private fun build(): AudioTrack {
        val n = RATE * 28 / 1000
        val pcm = ShortArray(n)
        var prev = 0f
        for (i in 0 until n) {
            val env = (1f - i.toFloat() / n).let { it * it }
            val noise = Random.nextFloat() * 2f - 1f
            val crisp = noise - prev * 0.85f
            prev = noise
            pcm[i] = (crisp * env * 0.6f * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        @Suppress("DEPRECATION")
        val t = AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC)
        t.write(pcm, 0, n)
        return t
    }

    fun tick() {
        val now = System.currentTimeMillis()
        if (now - lastPlay < 35) return
        lastPlay = now
        try {
            val t = track ?: build().also { track = it }
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop()
            t.reloadStaticData()
            t.play()
        } catch (e: Exception) { }
    }
}
