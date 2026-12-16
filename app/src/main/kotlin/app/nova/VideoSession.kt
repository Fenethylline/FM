package app.nova

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/** The video being watched. It outlives the full-screen viewer so the mini player can continue it. */
class VideoSession(context: Context, val file: File) {
    private val prefs = context.getSharedPreferences("video", Context.MODE_PRIVATE)

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()
        .apply {
            // Subtitles with the same name next to the video load automatically.
            val subtitles = listOf("srt" to MimeTypes.APPLICATION_SUBRIP, "vtt" to MimeTypes.TEXT_VTT)
                .mapNotNull { (extension, type) ->
                    val sibling = File(file.path.substringBeforeLast('.') + "." + extension)
                    if (!sibling.isFile) {
                        null
                    } else {
                        MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(sibling))
                            .setMimeType(type)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                    }
                }
            setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(file)).setSubtitleConfigurations(subtitles).build())
            seekTo(prefs.getLong(file.path, 0L))
            prepare()
            play()
        }

    fun save() {
        val finished = player.duration > 0 && player.currentPosition > player.duration - 5_000
        prefs.edit().putLong(file.path, if (finished) 0L else player.currentPosition).apply()
    }

    fun release() {
        save()
        player.release()
    }
}

@Composable
fun MiniVideoPlayer(session: VideoSession, onExpand: () -> Unit, onClose: () -> Unit) {
    var playing by remember(session) { mutableStateOf(session.player.isPlaying) }
    DisposableEffect(session) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        session.player.addListener(listener)
        onDispose { session.player.removeListener(listener) }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp))
            .clickable(onClick = onExpand)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(session.file, Modifier.size(64.dp, 48.dp).clip(RoundedCornerShape(16.dp)))
        Text(
            session.file.name,
            Modifier.weight(1f).padding(horizontal = 12.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconAction(if (playing) R.drawable.ic_pause else R.drawable.ic_play, stringResource(R.string.play)) {
            val player = session.player
            if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                player.play()
            }
        }
        IconAction(R.drawable.ic_close, stringResource(R.string.close), onClick = onClose)
    }
}
