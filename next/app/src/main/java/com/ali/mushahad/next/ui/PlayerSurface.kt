package com.ali.mushahad.next.ui

import android.view.View
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
    zoom: Boolean = false,
    controls: Boolean = false,
    /** Draw as normal content (for Shorts, previews, the floating player): no black strips while animating. */
    texture: Boolean = false
) {
    var view by remember { mutableStateOf<PlayerView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            (if (texture) android.view.LayoutInflater.from(ctx).inflate(com.ali.mushahad.next.R.layout.player_texture, null) as PlayerView
            else PlayerView(ctx)).apply {
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                useController = controls
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(true)
                resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
                view = this
            }
        },
        update = {
            it.useController = controls
            it.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            if (it.player !== player) it.player = player
        }
    )
    DisposableEffect(player) {
        // Only detach if the view still shows *this* player. When the screen swaps to the
        // other Shorts player, the view already holds the new one and must keep it
        // (detaching it here was what left the video black with sound only).
        onDispose { if (view?.player === player) view?.player = null }
    }
}

@Composable
fun rememberIsPlaying(player: Player): Boolean {
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return playing
}
