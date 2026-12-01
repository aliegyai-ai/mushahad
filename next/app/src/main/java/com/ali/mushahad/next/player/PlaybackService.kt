package com.ali.mushahad.next.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ali.mushahad.next.MainActivity

/**
 * Background playback: the main player lives in a media session, so the sound keeps going
 * with the screen off and the notification / lock screen / headphones can control it.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, QueuePlayer(Players.main(this)))
            .setSessionActivity(open)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // swiped away from recent apps while paused: stop completely
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { release() }
        session = null
        super.onDestroy()
    }
}

/** Makes ⏮ / ⏭ in the notification follow our playlist queue and autoplay. */
@OptIn(UnstableApi::class)
private class QueuePlayer(player: Player) : ForwardingPlayer(player) {
    private val extra = Player.Commands.Builder()
        .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .build()

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon().addAll(extra).build()

    override fun isCommandAvailable(command: Int): Boolean = extra.contains(command) || super.isCommandAvailable(command)

    override fun hasNextMediaItem() = Players.hasNext()
    override fun hasPreviousMediaItem() = Players.hasPrevious()
    override fun seekToNext() = Players.playNext()
    override fun seekToNextMediaItem() = Players.playNext()
    override fun seekToPrevious() { if (Players.hasPrevious() && currentPosition < 3000) Players.playPrevious() else seekTo(0) }
    override fun seekToPreviousMediaItem() { if (Players.hasPrevious()) Players.playPrevious() else seekTo(0) }
}
