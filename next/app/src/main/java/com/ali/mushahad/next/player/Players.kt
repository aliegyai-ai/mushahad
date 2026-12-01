package com.ali.mushahad.next.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.ali.mushahad.next.data.Net
import com.ali.mushahad.next.data.Vid
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * Three players: the main one (watch page + mini player), a muted one for the
 * home-page previews, and one for Shorts.
 */
@OptIn(UnstableApi::class)
object Players {
    private var mainPlayer: ExoPlayer? = null
    private var previewPlayer: ExoPlayer? = null
    private var shortsPlayer: ExoPlayer? = null
    private var shortsPlayer2: ExoPlayer? = null

    /** What the main player is showing (drives the watch page and the mini player). */
    val nowPlaying = mutableStateOf<Vid?>(null)

    /** URL of what is actually loaded in the main player. */
    var loadedUrl: String? = null
        private set

    private val dataSource by lazy {
        OkHttpDataSource.Factory(Net.client).setUserAgent(Net.USER_AGENT)
    }

    /** Shown on the watch page when a video can't be played. */
    val mainError = mutableStateOf<String?>(null)

    /** Highest quality the main player picks by default. */
    var mainMaxHeight = 720

    private var lastInfo: StreamInfo? = null
    private var fallbackStep = 0

    fun main(context: Context): ExoPlayer = mainPlayer ?: build(context).also { p ->
        mainPlayer = p
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = fallBack(p)

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) mainError.value = null
            }
        })
    }

    fun preview(context: Context): ExoPlayer = previewPlayer ?: build(context).also {
        it.volume = 0f
        it.repeatMode = Player.REPEAT_MODE_ONE
        previewPlayer = it
    }

    fun shorts(context: Context): ExoPlayer = shortsPlayer ?: build(context).also {
        it.repeatMode = Player.REPEAT_MODE_ONE
        shortsPlayer = it
    }

    /** Second Shorts player: prepares the next Short so swiping starts it instantly. */
    fun shorts2(context: Context): ExoPlayer = shortsPlayer2 ?: build(context).also {
        it.repeatMode = Player.REPEAT_MODE_ONE
        shortsPlayer2 = it
    }

    private fun build(context: Context) = ExoPlayer.Builder(context.applicationContext)
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var watchToken = 0

    /** Try simpler streams before giving up: 480p, then the single muxed (360p) file. */
    private fun fallBack(p: ExoPlayer) {
        val info = lastInfo ?: return
        fallbackStep++
        val src = when (fallbackStep) {
            1 -> mediaSource(info, maxHeight = 480, allowHls = false)
            2 -> muxedSource(info)
            else -> null
        }
        if (src == null) {
            mainError.value = "الفيديو ده مش راضي يشتغل. جرّب تاني بعد شوية."
            return
        }
        val pos = p.currentPosition
        p.setMediaSource(src)
        p.prepare()
        if (pos > 0) p.seekTo(pos)
        p.playWhenReady = true
        startWatchdog(p)
    }

    /** If the video hasn't started after 12 s (stuck loading), switch to a simpler stream. */
    private fun startWatchdog(p: ExoPlayer) {
        val token = ++watchToken
        handler.postDelayed({
            if (token == watchToken && p.playWhenReady && p.playbackState != Player.STATE_READY &&
                p.playbackState != Player.STATE_ENDED && p.currentPosition < 500
            ) fallBack(p)
        }, 12_000)
    }

    fun pauseAllExcept(keep: ExoPlayer?) {
        listOfNotNull(mainPlayer, previewPlayer, shortsPlayer, shortsPlayer2).filter { it !== keep }.forEach { it.pause() }
    }

    fun isOnUnmeteredNetwork(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /**
     * Builds something ExoPlayer can play from what the extractor found.
     * Preference: HLS (adaptive) → best video-only up to [maxHeight] + best audio → muxed stream.
     */
    fun mediaSource(info: StreamInfo, maxHeight: Int = 720, lightweight: Boolean = false, allowHls: Boolean = true): MediaSource? {
        val hls = info.hlsUrl
        if (!lightweight && allowHls && !hls.isNullOrBlank()) {
            return HlsMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(hls))
        }

        val muxed = info.videoStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedByDescending { it.height }

        if (lightweight) {
            // previews: the smallest muxed stream is enough and starts fastest
            val small = muxed.lastOrNull() ?: muxed.firstOrNull()
            if (small != null) return progressive(small.content)
        }

        val video = info.videoOnlyStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height in 1..maxHeight }
            .sortedWith(
                compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> { it.height }
                    .thenBy { if (it.format == MediaFormat.MPEG_4) 0 else 1 }
            )
            .firstOrNull()
        val audio = info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
            .sortedWith(
                compareBy<org.schabi.newpipe.extractor.stream.AudioStream> { if (it.format == MediaFormat.M4A) 0 else 1 }
                    .thenByDescending { it.averageBitrate }
            )
            .firstOrNull()

        if (video != null && audio != null) {
            return MergingMediaSource(true, progressive(video.content), progressive(audio.content))
        }
        val any = muxed.firstOrNull() ?: return null
        return progressive(any.content)
    }

    private fun muxedSource(info: StreamInfo): MediaSource? = info.videoStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        .maxByOrNull { it.height }?.let { progressive(it.content) }

    private fun progressive(url: String): MediaSource =
        ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(url))

    fun playMain(context: Context, vid: Vid, info: StreamInfo) {
        val player = main(context)
        lastInfo = info
        fallbackStep = 0
        mainError.value = null
        val source = mediaSource(info, maxHeight = mainMaxHeight) ?: run {
            mainError.value = "مفيش نسخة من الفيديو ده نقدر نشغّلها."
            return
        }
        pauseAllExcept(player)
        nowPlaying.value = vid
        loadedUrl = vid.url
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
        startWatchdog(player)
    }

    fun stopMain() {
        watchToken++
        mainPlayer?.stop()
        mainPlayer?.clearMediaItems()
        loadedUrl = null
        nowPlaying.value = null
    }

    val TIME_UNSET = C.TIME_UNSET
}
