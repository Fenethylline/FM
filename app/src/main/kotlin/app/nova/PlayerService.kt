package app.nova

import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Background music with notification and lock-screen controls. */
class PlayerService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val audioSession = getSystemService(AudioManager::class.java).generateAudioSessionId()
        player.audioSessionId = audioSession
        EqualizerHolder.attach(this, audioSession)
        SleepTimer.attach(player)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.mediaId?.takeIf { it.isNotEmpty() }?.let { History.add(this@PlayerService, "audio", it) }
            }
        })
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        SleepTimer.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        EqualizerHolder.release()
        super.onDestroy()
    }
}

/** Lives with the player, so the timer keeps running when the screen is closed. */
object SleepTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var player: Player? = null
    var minutes = 0
        private set
    private val stop = Runnable {
        minutes = 0
        player?.pause()
    }

    fun attach(target: Player) {
        player = target
    }

    fun set(value: Int) {
        handler.removeCallbacks(stop)
        minutes = value
        if (value > 0) handler.postDelayed(stop, value * 60_000L)
    }

    fun detach() {
        set(0)
        player = null
    }
}
