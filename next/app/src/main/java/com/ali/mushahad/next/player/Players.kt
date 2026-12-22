package com.ali.mushahad.next.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.launch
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
    var loadedUrl by mutableStateOf<String?>(null)
        private set

    private val dataSource by lazy {
        OkHttpDataSource.Factory(Net.client).setUserAgent(Net.USER_AGENT)
    }

    /** Shown on the watch page when a video can't be played. */
    val mainError = mutableStateOf<String?>(null)

    /** Highest quality the main player picks by default. */
    var mainMaxHeight = 720
    /** The TV shows its own «التالي خلال ٥ ثواني» card, so it turns this off. */
    var autoNextOnEnd = true

    private var lastInfo: StreamInfo? = null

    /** Chapters of the playing video: start (ms) and title. Empty when it has none. */
    fun chapters(): List<Pair<Long, String>> = try {
        lastInfo?.streamSegments?.map { it.startTimeSeconds * 1000L to (it.title ?: "") }?.sortedBy { it.first } ?: emptyList()
    } catch (_: Exception) { emptyList() }
    private var fallbackStep = 0

    // ---- queue (playlist) and autoplay ----

    /** Videos playing one after another (a playlist); empty = single video. */
    val queue = mutableStateOf<List<Vid>>(emptyList())
    val queueName = mutableStateOf("")
    val queueIndex = mutableStateOf(-1)

    /** What autoplay will start when this video ends (first suitable «التالي» video). */
    val upNext = mutableStateOf<Vid?>(null)

    private var appContext: Context? = null
    private val scope = kotlinx.coroutines.MainScope()

    fun setQueue(list: List<Vid>, start: Int, name: String) {
        queue.value = list
        queueIndex.value = start
        queueName.value = name
    }

    fun clearQueue() {
        queue.value = emptyList()
        queueIndex.value = -1
        queueName.value = ""
    }

    fun hasNext() = (queueIndex.value >= 0 && queueIndex.value + 1 < queue.value.size) ||
        (com.ali.mushahad.next.data.Store.autoplay.value && upNext.value != null)

    fun hasPrevious() = queueIndex.value > 0

    fun playNext() {
        val q = queue.value
        val i = queueIndex.value
        when {
            i >= 0 && i + 1 < q.size -> { queueIndex.value = i + 1; playVid(q[i + 1]) }
            com.ali.mushahad.next.data.Store.autoplay.value -> upNext.value?.let { clearQueue(); playVid(it) }
        }
    }

    fun playPrevious() {
        val i = queueIndex.value
        if (i > 0) { queueIndex.value = i - 1; playVid(queue.value[i - 1]) }
    }

    /** Loads and plays a video even when the watch page is closed (mini player / background). */
    fun playVid(vid: Vid) {
        val ctx = appContext ?: return
        if (loadedUrl != vid.url) leaveCurrent(stop = false)
        nowPlaying.value = vid
        if (playOffline(ctx, vid)) {
            com.ali.mushahad.next.data.Store.addHistory(vid)
            return
        }
        scope.launch {
            try {
                val info = com.ali.mushahad.next.data.Repo.streamInfo(vid.url)
                if (nowPlaying.value?.url != vid.url) return@launch
                val full = Vid.from(info).copy(thumb = vid.thumb.ifBlank { Vid.best(info.thumbnails) })
                if (loadedUrl != vid.url) playMain(ctx, full, info)
                com.ali.mushahad.next.data.Store.addHistory(full)
            } catch (e: Exception) {
                if (nowPlaying.value?.url == vid.url && loadedUrl != vid.url) {
                    mainPlayer?.let { it.stop(); it.clearMediaItems() } // don't leave the old video under this title
                    mainError.value = whyNot(ctx, e)
                }
            }
        }
    }

    /**
     * Another video was picked: the old one goes quiet right away instead of playing on under the
     * new title while that one loads. [stop] also empties the player; in the background we only
     * pause, so the notification (and with it the right to keep playing) stays.
     */
    fun leaveCurrent(stop: Boolean) {
        val p = mainPlayer ?: return
        commitWatch()
        watchToken++
        if (stop) { p.stop(); p.clearMediaItems() } else if (p.playbackState != Player.STATE_ENDED) p.pause()
        loadedUrl = null
        playing = null
        lastInfo = null
        upNext.value = null
        mainError.value = null
        resumedFrom.value = null
    }

    /** ▶ on a video that failed (or never loaded): get it again, from where it was. */
    fun retry() {
        val v = nowPlaying.value ?: return
        val pos = if (loadedUrl == v.url) mainPlayer?.currentPosition ?: 0L else 0L
        com.ali.mushahad.next.data.Repo.forget(v.url)
        leaveCurrent(stop = true)
        if (pos > 0 && !v.isLive) startAt = v.url to pos
        playVid(v)
    }

    private fun pickUpNext(info: StreamInfo) {
        val watched = com.ali.mushahad.next.data.Store.history.take(200).map { it.url }.toHashSet()
        // listening to music? then the next one may be music too
        val musicNow = com.ali.mushahad.next.data.Filters.isMusic(info.name.orEmpty(), info.uploaderName.orEmpty())
        upNext.value = info.relatedItems.filterIsInstance<org.schabi.newpipe.extractor.stream.StreamInfoItem>()
            .map { Vid.from(it) }
            .filter { !it.isShort && !it.isLive && it.url !in watched && com.ali.mushahad.next.data.Repo.isClean(it) && (musicNow || !com.ali.mushahad.next.data.Repo.musicHidden(it)) }
            .firstOrNull()
    }

    fun main(context: Context): ExoPlayer = mainPlayer ?: build(context).also { p ->
        mainPlayer = p
        appContext = context.applicationContext
        handler.postDelayed(tracker, 5000)
        // keep playing with the screen off; pause for calls / other apps' sound
        p.setWakeMode(C.WAKE_MODE_NETWORK)
        p.setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true
        )
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    // a live stream that was paused too long: jump to what's on now
                    p.seekToDefaultPosition()
                    p.prepare()
                } else if (!waitForNet(p, error) && !refreshLinks(error)) fallBack(p)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // one sound at a time: a home preview with its sound on gives way
                if (!isPlaying) { noteResume(); com.ali.mushahad.next.data.Resume.save(); return }
                previewPlayer?.let { if (it.volume > 0f) it.pause() }
                listOfNotNull(shortsPlayer, shortsPlayer2).forEach { it.pause() }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { mainError.value = null; netTries = 0 }
                if (state == Player.STATE_ENDED) { commitWatch(ended = true); if (autoNextOnEnd) playNext() }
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

    private fun build(context: Context) = ExoPlayer.Builder(context.applicationContext, CaptionRenderers(context.applicationContext))
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var watchToken = 0

    /** Why a video didn't open, in plain words. */
    fun whyNot(context: Context, e: Throwable): String = when (e) {
        is org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException -> "الفيديو ده عليه حد للسن، ويوتيوب مش بيفتحه من غير حساب."
        is org.schabi.newpipe.extractor.exceptions.PrivateContentException -> "الفيديو ده خاص."
        is org.schabi.newpipe.extractor.exceptions.PaidContentException,
        is org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException -> "الفيديو ده للمشتركين بفلوس بس."
        is org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException -> "الفيديو ده مش متاح في بلدك."
        is org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException,
        is org.schabi.newpipe.extractor.exceptions.ReCaptchaException -> "يوتيوب رافض الطلبات دلوقتي. استنى شوية وجرّب تاني."
        is org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException -> "الفيديو ده مش متاح على يوتيوب."
        else -> if (isOnline(context)) "معرفناش نفتح الفيديو ده. دوس ▶ علشان تجرّب تاني." else "مفيش نت. دوس ▶ لما يرجع."
    }

    private var netTries = 0

    /** The internet dropped: keep the quality and the place, and carry on by ourselves when it's back. */
    private fun waitForNet(p: ExoPlayer, error: PlaybackException): Boolean {
        val url = loadedUrl ?: return false
        val ctx = appContext ?: return false
        if (playing != null || (error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED &&
                error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)) return false
        if (isOnline(ctx) && ++netTries > 3) return false // there is internet, so that's not it
        mainError.value = "النت قطع. هنكمّل لوحدنا أول ما يرجع."
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (loadedUrl != url || p.playbackState != Player.STATE_IDLE) return
                if (isOnline(ctx)) p.prepare() else handler.postDelayed(this, 3000)
            }
        }, 3000)
        return true
    }

    private var linksRefreshedAt = 0L

    /**
     * YouTube refused the link (they stop working after a few hours): get new links (at most every 10 minutes) and
     * carry on from the same second. False = that's not the problem, try something else.
     */
    private fun refreshLinks(error: PlaybackException): Boolean {
        val url = loadedUrl ?: return false
        if ((linksRefreshedAt > 0 && android.os.SystemClock.elapsedRealtime() - linksRefreshedAt < 10 * 60_000L) || playing != null || error.errorCode != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return false
        linksRefreshedAt = android.os.SystemClock.elapsedRealtime()
        scope.launch {
            val info = try { com.ali.mushahad.next.data.Repo.streamInfo(url, fresh = true) } catch (_: Exception) { null }
            if (loadedUrl != url) return@launch // you moved on to another video
            if (info != null) {
                lastInfo = info
                chosenCaption.value = chosenCaption.value?.let { c -> captions().firstOrNull { it.tag == c.tag && it.auto == c.auto } }
            }
            if (info == null || !reloadKeepingPosition()) mainPlayer?.let { fallBack(it) }
        }
        return true
    }

    /** Try simpler streams before giving up: 480p, then the single muxed (360p) file. */
    private fun fallBack(p: ExoPlayer) {
        if (playing != null) {
            mainError.value = "الملف المتنزّل فيه مشكلة. امسحه من التنزيلات ونزّله تاني."
            return
        }
        val info = lastInfo ?: return
        fallbackStep++
        val src = when (fallbackStep) {
            1 -> mediaSource(info, maxHeight = 480, allowHls = false, meta = currentMeta, audioTrack = chosenAudio.value)?.let { withCaption(it) }
            2 -> muxedSource(info)
            else -> null
        }
        if (src == null) {
            mainError.value = "الفيديو ده مش راضي يشتغل. دوس ▶ علشان تجرّب تاني."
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
        val from = p.currentPosition // not 0 when it carries on from where you stopped
        handler.postDelayed({
            if (token == watchToken && p.playWhenReady && p.playbackState == Player.STATE_BUFFERING &&
                p.currentPosition - from < 500
            ) fallBack(p)
        }, 12_000)
    }

    /** Home preview and Shorts players: never play behind the app. */
    fun pauseSecondary() {
        listOfNotNull(previewPlayer, shortsPlayer, shortsPlayer2).forEach { it.pause() }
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
    fun mediaSource(info: StreamInfo, maxHeight: Int = 720, lightweight: Boolean = false, allowHls: Boolean = true, meta: androidx.media3.common.MediaMetadata? = null, audioTrack: String? = null): MediaSource? {
        val hls = info.hlsUrl
        // HLS carries the original sound only, so a dub needs the separate audio file
        if (!lightweight && allowHls && audioTrack == null && !hls.isNullOrBlank()) {
            return HlsMediaSource.Factory(dataSource).createMediaSource(item(hls, meta))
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
        val audio = AudioPick.pick(info, audioTrack)

        if (video != null && audio != null) {
            return MergingMediaSource(true, progressive(video.content, meta), progressive(audio.content))
        }
        val any = muxed.firstOrNull() ?: return null
        return progressive(any.content, meta)
    }

    private fun muxedSource(info: StreamInfo): MediaSource? = info.videoStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        .maxByOrNull { it.height }?.let { progressive(it.content, currentMeta) }

    /** Title / channel / picture shown in the notification and on the lock screen. */
    private var currentMeta: androidx.media3.common.MediaMetadata? = null

    private fun item(url: String, meta: androidx.media3.common.MediaMetadata?): MediaItem =
        if (meta == null) MediaItem.fromUri(url) else MediaItem.Builder().setUri(url).setMediaMetadata(meta).build()

    private fun progressive(url: String, meta: androidx.media3.common.MediaMetadata? = null): MediaSource =
        ProgressiveMediaSource.Factory(dataSource).createMediaSource(item(url, meta))

    // ---- downloaded videos play from the phone (no internet needed) ----

    private val fileSource by lazy {
        androidx.media3.datasource.DefaultDataSource.Factory(appContext!!)
    }

    private fun local(path: String, meta: androidx.media3.common.MediaMetadata?): MediaSource =
        ProgressiveMediaSource.Factory(fileSource).createMediaSource(item(android.net.Uri.fromFile(java.io.File(path)).toString(), meta))

    private fun offlineSource(d: com.ali.mushahad.next.data.Download, meta: androidx.media3.common.MediaMetadata?): MediaSource? {
        val a = java.io.File(d.audioFile)
        if (!a.exists()) return null
        if (d.audioOnly) return local(d.audioFile, meta)
        val v = java.io.File(d.videoFile)
        if (!v.exists()) return null
        return MergingMediaSource(true, local(d.videoFile, meta), local(d.audioFile, null))
    }

    // ---- how much of each video you watched (teaches the home page your taste) ----

    private var trackVid: Vid? = null
    private var trackMax = 0L
    private var trackDur = 0L

    private fun startTracking(vid: Vid) {
        commitWatch()
        trackVid = vid; trackMax = 0L; trackDur = 0L
    }

    private fun commitWatch(ended: Boolean = false) {
        val v = trackVid ?: return
        val p = mainPlayer
        if (p != null) {
            trackMax = maxOf(trackMax, p.currentPosition)
            if (p.duration > 0) trackDur = p.duration
        }
        if (p != null && loadedUrl == v.url) {
            if (ended) com.ali.mushahad.next.data.Resume.forget(v.url) else { noteResume(); com.ali.mushahad.next.data.Resume.save() }
        }
        val dur = if (trackDur > 0) trackDur else v.duration * 1000
        val frac = if (ended) 1.0 else if (dur > 0) trackMax.toDouble() / dur else 0.0
        com.ali.mushahad.next.data.Taste.watched(v, trackMax / 1000, frac)
        trackVid = null
    }

    /** Remembers where you are in the video. */
    private fun noteResume() {
        val v = trackVid ?: return
        val p = mainPlayer ?: return
        if (loadedUrl == v.url && p.duration > 0) com.ali.mushahad.next.data.Resume.note(v, p.currentPosition, p.duration)
    }

    /** Set when a video carried on from where you stopped, for the «من الأول» button. */
    val resumedFrom = mutableStateOf<Long?>(null)

    fun fromStart() {
        resumedFrom.value = null
        loadedUrl?.let { com.ali.mushahad.next.data.Resume.forget(it) }
        mainPlayer?.let { it.seekTo(0); it.play() }
    }

    /** The second to start [vid] from: what was asked for ([startAt]), else where you stopped last time. */
    private fun startPoint(vid: Vid): Long {
        val asked = startAt?.takeIf { it.first == vid.url }?.second ?: 0L
        startAt = null
        val stopped = if (asked > 0 || vid.isLive) 0L else com.ali.mushahad.next.data.Resume.at(vid.url)
        resumedFrom.value = stopped.takeIf { it > 0 }
        return maxOf(asked, stopped)
    }

    private val tracker = object : Runnable {
        override fun run() {
            mainPlayer?.let { p ->
                if (trackVid != null) {
                    trackMax = maxOf(trackMax, p.currentPosition)
                    if (p.duration > 0) trackDur = p.duration
                    if (p.isPlaying) noteResume()
                }
            }
            handler.postDelayed(this, 5000)
        }
    }

    /** The download playing now (null = from the internet). */
    private var playing: com.ali.mushahad.next.data.Download? = null

    /** A «صوت بس» download you opened from the downloads page: play the sound even with internet. */
    var soundOnlyUrl: String? = null

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /**
     * The download to play for this video, if any. A «صوت بس» one doesn't take the picture away:
     * it's used only when you asked for it, or when there's no internet.
     */
    fun downloadFor(context: Context, url: String): com.ali.mushahad.next.data.Download? {
        val sound = com.ali.mushahad.next.data.Downloads.soundFor(url)
        if (sound != null && soundOnlyUrl == url) return sound
        return com.ali.mushahad.next.data.Downloads.videoFor(url) ?: sound?.takeIf { !isOnline(context) }
    }

    /** Is what's loaded not what [downloadFor] would pick now (sound vs. picture)? */
    fun wrongVersion(context: Context, url: String): Boolean {
        if (loadedUrl != url) return false
        val wantSound = downloadFor(context, url)?.audioOnly == true
        return wantSound != (playing?.audioOnly == true)
    }

    /** Plays a finished download. Returns false if there is none (or its files are gone). */
    fun playOffline(context: Context, vid: Vid): Boolean {
        val d = downloadFor(context, vid.url) ?: return false
        val player = main(context)
        val meta = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(vid.title).setArtist(vid.channel).setDisplayTitle(vid.title)
            .apply { if (vid.thumb.isNotBlank()) setArtworkUri(android.net.Uri.parse(vid.thumb)) }
            .build()
        val src = offlineSource(d, meta) ?: return false
        startTracking(vid)
        playing = d
        currentMeta = meta
        lastInfo = null
        fallbackStep = 0
        mainError.value = null
        chosenQuality.value = null
        chosenCaption.value = null
        chosenAudio.value = null
        player.setPlaybackSpeed(speed.value)
        pauseAllExcept(player)
        nowPlaying.value = vid
        loadedUrl = vid.url
        player.setMediaSource(src, startPoint(vid))
        player.prepare()
        player.playWhenReady = true
        return true
    }

    /** Is what's playing now a download (so quality/fallback don't apply)? */
    fun playingOffline() = playing != null

    /** Video link + where to start it, for the next time that same video is loaded (used once). */
    var startAt: Pair<String, Long>? = null

    fun playMain(context: Context, vid: Vid, info: StreamInfo) {
        val player = main(context)
        if (playOffline(context, vid)) {
            lastInfo = info // keep details for «التالي»; picture & sound still come from the phone
            pickUpNext(info)
            return
        }
        lastInfo = info
        playing = null
        linksRefreshedAt = 0L
        netTries = 0
        fallbackStep = 0
        mainError.value = null
        startTracking(vid)
        pickUpNext(info)
        chosenQuality.value = null
        chosenAudio.value = AudioPick.defaultTrack(info)
        chosenCaption.value = autoCaption(info)
        player.setPlaybackSpeed(speed.value)
        currentMeta = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(vid.title).setArtist(vid.channel).setDisplayTitle(vid.title)
            .apply { if (vid.thumb.isNotBlank()) setArtworkUri(android.net.Uri.parse(vid.thumb)) }
            .build()
        val source = mediaSource(info, maxHeight = mainMaxHeight, meta = currentMeta, audioTrack = chosenAudio.value)?.let { withCaption(it) } ?: run {
            mainError.value = "مفيش نسخة من الفيديو ده نقدر نشغّلها."
            return
        }
        pauseAllExcept(player)
        nowPlaying.value = vid
        loadedUrl = vid.url
        val start = startPoint(vid)
        if (start > 0) player.setMediaSource(source, start) else player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
        startWatchdog(player)
    }

    fun stopMain() {
        commitWatch()
        watchToken++
        clearQueue()
        upNext.value = null
        mainPlayer?.stop()
        mainPlayer?.clearMediaItems()
        loadedUrl = null
        playing = null
        soundOnlyUrl = null
        nowPlaying.value = null
    }

    // ---- settings menu: quality / captions / speed ----

    /** Heights you can pick for what's playing (e.g. 1080, 720, 480 …). */
    fun qualities(): List<Int> = lastInfo?.videoOnlyStreams
        ?.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height > 0 }
        ?.map { it.height }?.distinct()?.sortedDescending() ?: emptyList()

    data class Caption(val label: String, val tag: String, val url: String, val auto: Boolean, val translated: Boolean = false)

    fun captions(): List<Caption> {
        val info = lastInfo ?: return emptyList()
        val subs = info.subtitles.filter { it.isUrl && it.format == MediaFormat.VTT }
        val list = subs
            .map { Caption(it.displayLanguageName ?: it.languageTag, it.languageTag, it.content, it.isAutoGenerated) }
            .distinctBy { it.tag + it.auto }
            .sortedWith(compareBy({ if (it.tag.startsWith("ar")) 0 else 1 }, { it.auto }))
        // no Arabic captions? ask YouTube to translate the video's own captions into Arabic
        if (list.any { it.tag.startsWith("ar") }) return list
        val src = subs.sortedBy { if (it.isAutoGenerated) 1 else 0 }.firstOrNull() ?: return list
        val url = src.content.replace(Regex("&tlang=[^&]*"), "") + "&tlang=ar"
        return listOf(Caption("عربي (مترجمة تلقائياً)", "ar", url, auto = true, translated = true)) + list
    }

    /** Arabic captions to turn on by themselves: non-Arabic video, no Arabic dub playing. */
    private fun autoCaption(info: StreamInfo): Caption? {
        if (!com.ali.mushahad.next.data.Store.autoArSubs.value) return null
        if (AudioPick.isArabicVideo(info) || chosenAudio.value != null) return null
        return captions().firstOrNull { it.tag.startsWith("ar") }
    }

    // ---- sound language (original / Arabic dub / other dubs) ----

    /** null = the original sound. */
    val chosenAudio = mutableStateOf<String?>(null)

    fun lastUrl(): String? = lastInfo?.url

    fun audioTracks(): List<AudioPick.Track> = lastInfo?.let { AudioPick.tracks(it) } ?: emptyList()

    fun audioLabel(): String? {
        val id = chosenAudio.value ?: return null
        return audioTracks().firstOrNull { it.id == id }?.label
    }

    fun setAudio(id: String?) {
        val info = lastInfo ?: return
        val orig = AudioPick.tracks(info).firstOrNull { it.original }?.id
        chosenAudio.value = if (id == orig) null else id
        // Arabic sound on → the Arabic text is no longer needed; back to original → bring it back
        val cc = chosenCaption.value
        if (chosenAudio.value != null && cc != null && cc.tag.startsWith("ar") && cc.auto) chosenCaption.value = null
        else if (chosenAudio.value == null && cc == null) chosenCaption.value = autoCaption(info)
        reloadKeepingPosition()
    }

    /** null = auto (720 or adaptive). */
    val chosenQuality = mutableStateOf<Int?>(null)
    val chosenCaption = mutableStateOf<Caption?>(null)
    val speed = mutableStateOf(1f)

    fun setSpeed(s: Float) {
        speed.value = s
        mainPlayer?.setPlaybackSpeed(s)
    }

    fun setQuality(q: Int?) {
        chosenQuality.value = q
        reloadKeepingPosition()
    }

    fun setCaption(c: Caption?) {
        chosenCaption.value = c
        reloadKeepingPosition()
    }

    /** False = nothing to reload (a download, or no stream fits). */
    private fun reloadKeepingPosition(): Boolean {
        val p = mainPlayer ?: return false
        if (playing != null) return false
        val info = lastInfo ?: return false
        val q = chosenQuality.value
        val a = chosenAudio.value
        val base = (if (q == null) mediaSource(info, maxHeight = mainMaxHeight, meta = currentMeta, audioTrack = a) else mediaSource(info, maxHeight = q, allowHls = false, meta = currentMeta, audioTrack = a)) ?: return false
        val pos = p.currentPosition
        val wasPlaying = p.playWhenReady
        fallbackStep = 0
        // a live stream starts from now, not from where it was
        if (info.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM) p.setMediaSource(withCaption(base))
        else p.setMediaSource(withCaption(base), pos)
        p.prepare()
        p.playWhenReady = wasPlaying
        startWatchdog(p)
        return true
    }

    /** Adds a captions track to any source (used by the Shorts players). */
    fun withCaptionFor(src: MediaSource, c: Caption?): MediaSource {
        c ?: return src
        val config = MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(c.url))
            .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT).setLanguage(c.tag)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        val sub = androidx.media3.exoplayer.source.SingleSampleMediaSource.Factory(dataSource).createMediaSource(config, C.TIME_UNSET)
        return MergingMediaSource(true, src, sub)
    }

    /** Captions a video offers, with an Arabic auto-translation first when it has no Arabic ones. */
    fun captionsOf(info: StreamInfo): List<Caption> {
        val subs = info.subtitles.filter { it.isUrl && it.format == MediaFormat.VTT }
        val list = subs.map { Caption(it.displayLanguageName ?: it.languageTag, it.languageTag, it.content, it.isAutoGenerated) }
            .distinctBy { it.tag + it.auto }.sortedWith(compareBy({ if (it.tag.startsWith("ar")) 0 else 1 }, { it.auto }))
        if (list.any { it.tag.startsWith("ar") }) return list
        val src = subs.sortedBy { if (it.isAutoGenerated) 1 else 0 }.firstOrNull() ?: return list
        return listOf(Caption("عربي (مترجمة تلقائياً)", "ar", src.content.replace(Regex("&tlang=[^&]*"), "") + "&tlang=ar", auto = true, translated = true)) + list
    }

    private fun withCaption(src: MediaSource): MediaSource {
        val c = chosenCaption.value ?: return src
        val config = MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(c.url))
            .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT)
            .setLanguage(c.tag)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val sub = androidx.media3.exoplayer.source.SingleSampleMediaSource.Factory(dataSource).createMediaSource(config, C.TIME_UNSET)
        return MergingMediaSource(true, src, sub)
    }

    val TIME_UNSET = C.TIME_UNSET
}
