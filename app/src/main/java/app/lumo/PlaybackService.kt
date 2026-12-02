package app.lumo

import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private var counted = false

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (player?.isPlaying == true) handler.postDelayed(this, 250)
        }
    }

    companion object {
        @Volatile var player: ExoPlayer? = null
        @Volatile var sleepAt: Long = 0L
        private val h = Handler(Looper.getMainLooper())
        private val sleepRunnable = Runnable { player?.pause(); sleepAt = 0L }

        /** Sleep timer lives in the service, so it still works when the app screen is closed. */
        fun setSleep(ms: Long) {
            h.removeCallbacks(sleepRunnable)
            if (ms > 0) {
                sleepAt = System.currentTimeMillis() + ms
                h.postDelayed(sleepRunnable, ms)
            } else sleepAt = 0L
        }
    }

    private fun tick() {
        val p = player ?: return
        val s = LumoApp.settings
        val fadeMs = s.fadeSec * 1000L
        val d = p.duration
        if (fadeMs > 0 && d > fadeMs * 3 && p.isPlaying) {
            val edge = minOf(p.currentPosition, d - p.currentPosition)
            p.volume = (edge.toFloat() / fadeMs).coerceIn(0f, 1f)
        } else if (p.volume != 1f) {
            p.volume = 1f
        }
        if (!counted && p.isPlaying && d > 0 && p.currentPosition > minOf(30000L, d / 2)) {
            counted = true
            p.currentMediaItem?.mediaId?.toLongOrNull()?.let { s.countPlay(it) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player = exo
        AudioFx.init(applicationContext, exo.audioSessionId)
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) { handler.removeCallbacks(ticker); handler.post(ticker) }
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { counted = false }
            override fun onEvents(p: Player, events: Player.Events) { LumoWidget.update(applicationContext) }
        })
        session = MediaSession.Builder(this, exo).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        AudioFx.release()
        val exo = player
        player = null
        session?.release()
        exo?.release()
        session = null
        super.onDestroy()
    }
}
