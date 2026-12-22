package com.ali.mushahad.next.player

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer

/**
 * Captions come to the player as plain VTT files next to the video ([Players.withCaptionFor]).
 * media3 refuses those unless this switch is on, and stops the whole video with an error.
 */
@OptIn(UnstableApi::class)
class CaptionRenderers(context: Context) : DefaultRenderersFactory(context) {
    @Suppress("DEPRECATION")
    override fun buildTextRenderers(
        context: Context, output: TextOutput, outputLooper: Looper, extensionRendererMode: Int, out: ArrayList<Renderer>
    ) {
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
        out.forEach { (it as? TextRenderer)?.experimentalSetLegacyDecodingEnabled(true) }
    }
}
