package com.ali.mushahad.next.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.common.Player
import com.ali.mushahad.next.data.FeedEntry
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import com.ali.mushahad.next.player.Players
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Opens a video. [soundOnly]: play its «صوت بس» download (from the downloads page). */
fun openVideo(vid: Vid, soundOnly: Boolean = false) {
    if (vid.isShort && !vid.isLive) {
        // shorts open in the vertical shorts player, like YouTube
        val list = (listOf(vid) + AppState.homeShorts.value).distinctBy { it.url }
        AppState.openShorts(list, 0)
        return
    }
    // a video opened on its own leaves any playlist that was playing
    if (Players.queue.value.none { it.url == vid.url }) Players.clearQueue()
    else Players.queueIndex.value = Players.queue.value.indexOfFirst { it.url == vid.url }
    Players.soundOnlyUrl = if (soundOnly) vid.url else null
    switchTo(vid)
    AppState.watchOpen.value = true // on top of the page you were on (search results stay under it)
}

/** Makes [vid] the current video; whatever was playing stops at once. */
private fun switchTo(vid: Vid) {
    if (Players.loadedUrl != vid.url || Players.wrongVersion(com.ali.mushahad.next.App.instance, vid.url)) Players.leaveCurrent(stop = true)
    if (Players.nowPlaying.value?.url != vid.url) Players.nowPlaying.value = vid
}

/**
 * «إخفاء فيديوهات المزيكا» on / off. Turning it on clears them from the page at once;
 * turning it off brings them back with the next refresh.
 */
fun toggleHideMusic(context: android.content.Context) {
    val on = !Store.noMusic.value
    Store.setNoMusic(context, on)
    if (on) {
        AppState.homeEntries.value = Repo.withoutMusic(AppState.homeEntries.value)
        AppState.homeShorts.value = AppState.homeShorts.value.filterNot(Repo::musicHidden)
    } else AppState.homeLoaded.value = false
    android.widget.Toast.makeText(
        context, if (on) "هنخفي فيديوهات المزيكا من الاقتراحات" else "فيديوهات المزيكا هترجع مع أول تحديث للرئيسية", android.widget.Toast.LENGTH_SHORT
    ).show()
}

/**
 * «مش مهتم» ([channel] = false) or «مش عايز اقتراحات من القناة دي» ([channel] = true).
 * On the home page the video turns into YouTube's little card with «تراجع» (and the channel's other
 * videos leave the page); anywhere else a short message says it's done.
 */
fun hideFromHome(context: android.content.Context, v: Vid, channel: Boolean) {
    // only one card at a time: the older one just goes away
    dismissHidden()
    val before = AppState.homeEntries.value
    val score = com.ali.mushahad.next.data.Taste.channelScore(v.channelUrl)
    if (channel) com.ali.mushahad.next.data.Taste.blockChannel(v.channelUrl) else com.ali.mushahad.next.data.Taste.notInterested(v)
    if (before.none { it is FeedEntry.Video && it.vid.url == v.url }) {
        android.widget.Toast.makeText(
            context, if (channel) "مش هنقترح «${v.channel}» تاني" else "تمام، هنقلّل الفيديوهات اللي زي ده", android.widget.Toast.LENGTH_SHORT
        ).show()
        return
    }
    val key = Store.channelKey(v.channelUrl)
    val sameChannel: (Vid) -> Boolean = { x -> channel && v.channelUrl.isNotBlank() && Store.channelKey(x.channelUrl) == key }
    AppState.homeEntries.value = before.mapNotNull { e ->
        when (e) {
            // the tapped video stays: it's drawn as the «تراجع» card
            is FeedEntry.Video -> if (e.vid.url != v.url && sameChannel(e.vid)) null else e
            is FeedEntry.Shelf -> e.copy(vids = e.vids.filterNot(sameChannel)).takeIf { it.vids.isNotEmpty() }
            is FeedEntry.Shorts -> e.copy(shorts = e.shorts.filterNot(sameChannel)).takeIf { it.shorts.isNotEmpty() }
        }
    }
    AppState.hiddenNote.value = HiddenNote(v, channel, score, before)
}

/** «تراجع»: the channel / video counts like before, and the page comes back as it was. */
fun undoHide() {
    val n = AppState.hiddenNote.value ?: return
    com.ali.mushahad.next.data.Taste.undo(n.vid, n.scoreBefore)
    AppState.homeEntries.value = n.feedBefore
    AppState.hiddenNote.value = null
}

/** ✕ on the card (or a newer one): the card goes, the choice stays. */
fun dismissHidden() {
    val n = AppState.hiddenNote.value ?: return
    AppState.homeEntries.value = AppState.homeEntries.value.filterNot { it is FeedEntry.Video && it.vid.url == n.vid.url }
    AppState.hiddenNote.value = null
}

/** Plays a list one video after another, starting at [start]. */
fun playQueue(list: List<Vid>, start: Int, name: String) {
    val l = list.uniq()
    if (l.isEmpty()) return
    val i = start.coerceIn(0, l.size - 1)
    Players.setQueue(l, i, name)
    Players.soundOnlyUrl = null
    switchTo(l[i])
    AppState.watchOpen.value = true
    AppState.searchOpen.value = false
    AppState.playlistOpen.value = null
}

@OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.FlowPreview::class)
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by AppState.homeEntries
    val hidden by AppState.hiddenNote
    val loading by AppState.homeLoading
    val listState = rememberLazyListState()

    var pending by remember { mutableStateOf<Repo.Home?>(null) }

    fun show(home: Repo.Home) {
        AppState.hiddenNote.value = null // a fresh page has no «تراجع» card
        AppState.homeEntries.value = home.entries
        AppState.homeShorts.value = home.shorts
        // open the first few videos' details in the background so tapping them starts faster
        scope.launch {
            home.entries.filterIsInstance<FeedEntry.Video>().take(3).forEach {
                try { Repo.streamInfo(it.vid.url) } catch (_: Exception) { }
            }
        }
    }

    fun load(userAsked: Boolean = false) {
        if (AppState.homeLoading.value) return
        AppState.homeLoading.value = true
        pending = null
        scope.launch {
            var shownPartial = false
            try {
                val home = Repo.home { partial ->
                    scope.launch {
                        // fill an empty page right away; never jump a page you're reading
                        if (AppState.homeEntries.value.isEmpty() && AppState.homeLoading.value) {
                            show(partial)
                            shownPartial = true
                        }
                    }
                }
                val atTop = listState.firstVisibleItemIndex <= 1
                if (AppState.homeEntries.value.isEmpty() || shownPartial || userAsked || atTop) show(home)
                else pending = home // offer it with the «فيديوهات جديدة» pill instead
                AppState.homeLoaded.value = true
                AppState.homeLoadedAt = System.currentTimeMillis()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    Store.saveHome(home.entries, home.shorts)
                    com.ali.mushahad.next.data.Taste.markHomeSeen()
                }
            } catch (e: Exception) {
                android.util.Log.e("Home", "load failed", e)
            } finally {
                AppState.homeLoading.value = false
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!AppState.homeLoaded.value) {
            // last session's feed appears instantly, then a fresh one loads behind it
            if (AppState.homeEntries.value.isEmpty()) {
                val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Store.loadHome() }
                if (cached != null && cached.entries.isNotEmpty()) {
                    AppState.homeEntries.value = Repo.withoutMusic(cached.entries)
                    AppState.homeShorts.value = cached.shorts.filterNot(Repo::musicHidden)
                }
            }
            load()
        }
    }
    // the home page refreshes itself: every 30 minutes while open, and when you come back
    // to the app after 10+ minutes (never jumps the page you're reading — see the pill)
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            if (System.currentTimeMillis() - AppState.homeLoadedAt > 30 * 60_000L) load()
        }
    }
    LaunchedEffect(AppState.resumeTick.value) {
        if (AppState.homeLoadedAt > 0 && System.currentTimeMillis() - AppState.homeLoadedAt > 10 * 60_000L) load()
    }
    // channels added from a file have no picture yet: fetch them quietly
    LaunchedEffect(Store.subscriptions.size) {
        try { Repo.fillMissingChannelInfo(40) } catch (_: Exception) { }
    }

    // ---- autoplay preview of the video in the middle of the screen ----
    var previewUrl by remember { mutableStateOf<String?>(null) }
    var previewReady by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }
    var previewCc by remember { mutableStateOf(false) }   // CC button on the preview (Arabic first)
    /** The preview you turned the sound on for: it stays put and follows you as a floating card. */
    var pinned by remember { mutableStateOf<Vid?>(null) }
    val previewPlayer = remember { Players.preview(context) }
    /** Its card has (mostly) scrolled out of sight → show the floating card instead. */
    val floating by remember {
        derivedStateOf {
            val p = pinned ?: return@derivedStateOf false
            if (previewUrl != p.url) return@derivedStateOf false
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == "v:" + p.url } ?: return@derivedStateOf true
            val shown = minOf(item.offset + item.size, info.viewportEndOffset) - maxOf(item.offset, info.viewportStartOffset)
            shown < item.size * 0.35f
        }
    }

    /** The preview's source, with captions when CC is on. */
    fun previewSource(info: org.schabi.newpipe.extractor.stream.StreamInfo): androidx.media3.exoplayer.source.MediaSource? {
        val base = Players.mediaSource(info, lightweight = true) ?: return null
        return if (previewCc) Players.withCaptionFor(base, Players.captionsOf(info).firstOrNull()) else base
    }

    /** CC on the preview: reload the same video with / without captions, from the same second. */
    fun togglePreviewCc() {
        previewCc = !previewCc
        val url = previewUrl ?: return
        scope.launch {
            try {
                val info = Repo.streamInfo(url)
                val src = previewSource(info) ?: return@launch
                if (previewUrl != url) return@launch
                previewPlayer.setMediaSource(src, previewPlayer.currentPosition)
                previewPlayer.prepare()
                previewPlayer.playWhenReady = true
            } catch (_: Exception) { }
        }
    }
    val watchOpen by AppState.watchOpen
    // starts over when you come back from a video or from another app
    val covered = watchOpen || AppState.pageOpen()
    LaunchedEffect(entries, covered, AppState.resumeTick.value) {
        var job: Job? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo
                .filter { it.key is String && (it.key as String).startsWith("v:") }
                .minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }
                ?.key as? String
        }.distinctUntilChanged().debounce(700).collect { key ->
            // a preview with sound on keeps playing (it floats) instead of jumping to the next card
            if (pinned != null) return@collect
            job?.cancel()
            previewReady = false
            previewPlayer.stop()
            // the «تراجع» card isn't a video to preview
            val url = key?.removePrefix("v:")?.takeIf { it != AppState.hiddenNote.value?.vid?.url }
            previewUrl = url
            val allowed = !Store.previewOnWifiOnly.value || Players.isOnUnmeteredNetwork(context)
            if (url != null && allowed && !covered) {
                job = launch {
                    try {
                        val info = Repo.streamInfo(url)
                        val src = previewSource(info) ?: return@launch
                        if (previewUrl != url) return@launch
                        previewPlayer.setMediaSource(src)
                        previewPlayer.volume = if (muted) 0f else 1f
                        previewPlayer.prepare()
                        previewPlayer.playWhenReady = true
                    } catch (e: Exception) {
                        android.util.Log.w("Home", "preview failed: ${e.message}")
                    }
                }
            }
        }
    }
    DisposableEffect(previewPlayer) {
        val l = object : Player.Listener {
            override fun onRenderedFirstFrame() { previewReady = true }
        }
        previewPlayer.addListener(l)
        onDispose {
            previewPlayer.removeListener(l)
            previewPlayer.stop()
        }
    }
    LaunchedEffect(watchOpen) {
        if (watchOpen) {
            previewPlayer.stop(); previewReady = false
            // any video opened full: the floating card is done, and previews go back to silent
            pinned = null; muted = true; previewPlayer.volume = 0f
        }
    }

    Column(Modifier.fillMaxSize()) {
        var pulled by remember { mutableStateOf(false) }
        LaunchedEffect(loading) { if (!loading) pulled = false }
        PullToRefreshBox(isRefreshing = pulled && loading, onRefresh = { pulled = true; load(userAsked = true) }, modifier = Modifier.fillMaxSize()) {
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loading) {
                        HomeSkeleton()
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                            Text("معرفناش نجيب الفيديوهات", style = G.t(15, FontWeight.SemiBold))
                            Spacer(Modifier.height(10.dp))
                            Text("اسحب لتحت علشان تحاول تاني", style = G.t(13, color = G.muted))
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize()) {
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (Store.subscriptions.isEmpty() && Store.history.isEmpty()) {
                        item(key = "import") { ImportHint() }
                    }
                    itemsIndexed(entries, key = { i, e -> when (e) { is FeedEntry.Video -> "v:" + e.vid.url; is FeedEntry.Shelf -> "r:$i:" + e.title; else -> "s:$i" } }) { _, e ->
                        when (e) {
                            is FeedEntry.Video -> if (hidden?.vid?.url == e.vid.url) HiddenCard(hidden!!) else VideoCard(
                                e.vid,
                                // while it floats, the video lives in the floating card, not here
                                previewing = previewUrl == e.vid.url && previewReady && !floating,
                                attached = previewUrl == e.vid.url && !floating,
                                previewPlayer = previewPlayer,
                                muted = muted,
                                onToggleMute = {
                                    muted = !muted
                                    previewPlayer.volume = if (muted) 0f else 1f
                                    if (!muted) Players.main(context).pause() // one sound at a time
                                    pinned = if (muted) null else e.vid
                                },
                                ccOn = previewCc,
                                onToggleCc = { togglePreviewCc() }
                            )
                            is FeedEntry.Shorts -> ShortsGrid(e.shorts)
                            is FeedEntry.Shelf -> VideoShelf(e.title, e.vids)
                        }
                    }
                }
                pending?.let { fresh ->
                    Row(
                        Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                            .clip(RoundedCornerShape(20.dp)).background(G.accent)
                            .clickable {
                                show(fresh)
                                pending = null
                                scope.launch { listState.scrollToItem(0) }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("↑  فيديوهات جديدة", style = G.t(13, FontWeight.Bold, G.accentInk, 1.2f))
                    }
                }
                val p = pinned
                if (floating && p != null) FloatingPreviewCard(
                    vid = p, player = previewPlayer, muted = muted, ccOn = previewCc,
                    onToggleMute = {
                        muted = !muted
                        previewPlayer.volume = if (muted) 0f else 1f
                        if (!muted) Players.main(context).pause()
                    },
                    onToggleCc = { togglePreviewCc() },
                    onClose = {
                        pinned = null
                        muted = true
                        previewPlayer.volume = 0f
                        previewPlayer.stop()
                        previewReady = false
                    },
                    onOpen = {
                        // the watch page picks up from this second (unless you had got further before)
                        val at = previewPlayer.currentPosition
                        Players.startAt = if (at > com.ali.mushahad.next.data.Resume.at(p.url)) p.url to at else null
                        pinned = null
                        muted = true
                        previewPlayer.volume = 0f
                        openVideo(p)
                    }
                )
                }
            }
        }
    }
}

/** Grey placeholder cards with a soft shimmer while the first feed loads. */
@Composable
fun HomeSkeleton() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(
        0.45f, 0.9f,
        androidx.compose.animation.core.infiniteRepeatable<Float>(
            androidx.compose.animation.core.tween<Float>(800), androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "a"
    )
    val c = G.surface2.copy(alpha = a)
    Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(3) {
            Column {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(c))
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(c))
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth(0.55f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(c))
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportHint() {
    Column(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(G.accentSoft)
            .clickable { AppState.tab.value = Tab.YOU }.padding(16.dp)
    ) {
        Text("هات اشتراكاتك وسجلك من مُشاهَد القديم", style = G.t(15, FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text("علشان الرئيسية تبقى على ذوقك. دوس هنا وهتلاقي «استيراد» في صفحة أنت.", style = G.t(13, color = G.text2))
    }
}

@Composable
fun VideoCard(
    vid: Vid,
    previewing: Boolean = false,
    previewPlayer: androidx.media3.exoplayer.ExoPlayer? = null,
    attached: Boolean = previewing,
    muted: Boolean = true,
    onToggleMute: () -> Unit = {},
    music: Boolean = false,
    ccOn: Boolean = false,
    onToggleCc: (() -> Unit)? = null
) {
    val liked = Store.liked.contains(vid.url)
    val saved = Store.isSaved(vid.url)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)).background(G.surface)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable(onClickLabel = vid.title) { openVideo(vid) }) {
            // the video surface must be there before the first frame can be drawn;
            // the picture stays on top of it until the video really shows
            if (attached && previewPlayer != null) PlayerSurface(previewPlayer, Modifier.fillMaxSize(), zoom = true, texture = true)
            if (!previewing) Img(vid.thumb, Modifier.fillMaxSize())
            if (previewing && previewPlayer != null) {
                Column(Modifier.align(Alignment.TopStart).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x80000000))) {
                        IconBtn(if (muted) Ic.MUTED else Ic.SOUND, if (muted) "تشغيل الصوت" else "كتم الصوت", Color.White, 38.dp, 18.dp, onClick = onToggleMute)
                    }
                    // captions, under the sound button like YouTube
                    if (onToggleCc != null) Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x80000000))) {
                        IconBtn(Ic.CC, if (ccOn) "إخفاء الترجمة" else "إظهار الترجمة", Color.White, 38.dp, 18.dp, filled = ccOn, onClick = onToggleCc)
                    }
                }
            }
            DurationBadge(vid.duration, vid.isLive, music)
            WatchedBar(vid.url)
        }
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 6.dp)) {
            Text(
                vid.title, style = G.t(16, FontWeight.Medium, line = 1.35f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp).clickable { openVideo(vid) }
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.BottomCenter) {
                    Avatar(vid.avatar, vid.channel, 38.dp,
                        Modifier.then(if (vid.isLive) Modifier.border(2.dp, G.red, CircleShape).padding(3.dp) else Modifier)
                            .clip(CircleShape).clickable { openChannel(com.ali.mushahad.next.data.Channel(vid.channelUrl, vid.channel, vid.avatar)) })
                    if (vid.isLive) Text(
                        "بث مباشر", style = G.t(9, FontWeight.Bold, Color.White, 1.1f), maxLines = 1,
                        modifier = Modifier.offset(y = 6.dp).clip(RoundedCornerShape(3.dp)).background(G.red).padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp).clickable { openChannel(com.ali.mushahad.next.data.Channel(vid.channelUrl, vid.channel, vid.avatar)) }) {
                    Text(vid.channel, style = G.t(14, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cardMeta(vid), style = G.t(14, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconBtn(Ic.MORE_H, "خيارات أخرى", G.text, 44.dp, 24.dp) { AppState.sheetFor.value = vid }
            }
            Row(Modifier.fillMaxWidth().padding(start = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ic.LIKE, "أعجبني", G.text, 44.dp, 24.dp, filled = liked) {
                    if (!liked) com.ali.mushahad.next.data.Taste.liked(vid)
                    Store.toggleLike(vid.url, vid)
                }
                IconBtn(Ic.COMMENT, "التعليقات", G.text, 44.dp, 24.dp) { openVideo(vid) }
                IconBtn(Ic.SAVE, "حفظ", G.text, 44.dp, 24.dp, filled = saved) { Store.toggleSaved(vid) }
            }
        }
    }
}

/** A titled row of smaller cards you swipe sideways, like YouTube's «محتوى جديد لك». */
@Composable
fun VideoShelf(title: String, vids: List<Vid>) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = G.t(20, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(vids.size, key = { "sh:" + vids[it].url }) { i ->
                val v = vids[i]
                Column(Modifier.fillParentMaxWidth(0.82f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = v.title) { openVideo(v) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
                        Img(v.thumb, Modifier.fillMaxSize())
                        DurationBadge(v.duration, v.isLive)
                        WatchedBar(v.url)
                    }
                    Row(Modifier.padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(end = 4.dp)) {
                            Text(v.title, style = G.t(15, FontWeight.Medium, line = 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(v.channel, style = G.t(13, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cardMeta(v), style = G.t(13, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconBtn(Ic.MORE_V, "خيارات أخرى", G.text, 36.dp, 20.dp) { AppState.sheetFor.value = v }
                    }
                }
            }
        }
    }
}

/** «▷ 31 ألف  قبل 6 ساعات» — the short line under the channel name. */
fun cardMeta(v: Vid): String =
    listOf(if (v.views >= 0) fmtViews(v.views) else "", fmtWhen(v.published, v.whenText)).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
fun ShortsGrid(shorts: List<Vid>) {
    val all = AppState.homeShorts.value
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(G.surface).padding(bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Shorts", style = G.t(22, FontWeight.Bold, line = 1.2f), modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        }
        shorts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { s ->
                    ShortTile(s, Modifier.weight(1f)) {
                        val list = all.ifEmpty { shorts }
                        AppState.openShorts(list, list.indexOfFirst { it.url == s.url }.coerceAtLeast(0))
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** «Shorts» under a video: one row you swipe sideways (YouTube's watch page), with the view count on each. */
@Composable
fun ShortsRow(shorts: List<Vid>) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.of(Ic.SHORTS, filled = true), null, tint = G.red, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shorts", style = G.t(20, FontWeight.Bold, line = 1.2f))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shorts.size, key = { "rs:" + shorts[it].url }) { i ->
                // opens the Shorts player with exactly this row
                ShortTile(shorts[i], Modifier.width(158.dp), views = true) { AppState.openShorts(shorts, i) }
            }
        }
    }
}

@Composable
private fun ShortTile(s: Vid, modifier: Modifier, views: Boolean = false, onClick: () -> Unit) {
    val fresh = s.published > 0 && System.currentTimeMillis() - s.published < 24 * 3600_000L
    Box(modifier.aspectRatio(0.67f).clip(RoundedCornerShape(3.dp)).clickable(onClickLabel = s.title, onClick = onClick)) {
        Img(s.thumb, Modifier.fillMaxSize(), tall = true)
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB8000000))))
                .padding(start = 12.dp, end = 12.dp, top = 48.dp, bottom = 12.dp)
        ) {
            Column {
                Text(s.title, style = G.t(15, FontWeight.Medium, Color.White, 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (views && s.views >= 0) Text(fmtViews(s.views), style = G.t(13, color = Color(0xDDFFFFFF), line = 1.3f), maxLines = 1)
            }
        }
        if (fresh) {
            Text(
                "جديد", style = G.t(14, FontWeight.Medium, Color.Black, 1.2f),
                modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopRight).padding(10.dp)
                    .clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
        Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft)) {
            IconBtn(Ic.MORE_H, "خيارات أخرى", Color.White, 42.dp, 24.dp, filled = true) { AppState.sheetFor.value = s }
        }
    }
}

/**
 * YouTube's floating card: a home preview playing with sound follows you when you scroll away from it.
 * The video (✕ and pause on top, CC and sound at the bottom, time left), a red progress line,
 * then the title, channel and buttons. Drag it to the top or the bottom; tap the video to open it
 * on the watch page from the same second.
 */
@Composable
private fun FloatingPreviewCard(
    vid: Vid,
    player: androidx.media3.exoplayer.ExoPlayer,
    muted: Boolean,
    ccOn: Boolean,
    onToggleMute: () -> Unit,
    onToggleCc: () -> Unit,
    onClose: () -> Unit,
    onOpen: () -> Unit
) {
    val playing = rememberIsPlaying(player)
    var progress by remember { mutableFloatStateOf(0f) }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            val d = player.duration
            val pos = player.currentPosition
            progress = if (d > 0) (pos.toFloat() / d).coerceIn(0f, 1f) else 0f
            left = if (d > 0) ((d - pos) / 1000).coerceAtLeast(0L) else 0L
            delay(500)
        }
    }
    val liked = Store.liked.contains(vid.url)
    val saved = Store.isSaved(vid.url)
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxH = constraints.maxHeight.toFloat()
        var cardH by remember { mutableIntStateOf(0) }
        val y = remember { Animatable(0f) }
        val lowest = (maxH - cardH).coerceAtLeast(0f)
        Column(
            Modifier
                .offset { IntOffset(0, y.value.roundToInt()) }
                .fillMaxWidth()
                .onSizeChanged { cardH = it.height }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(G.surface)
                .pointerInput(lowest) {
                    var lastMove = 0f
                    detectVerticalDragGestures(
                        onDragEnd = {
                            // settle at the top or the bottom: where it's nearer, or where it was last pushed
                            val toBottom = if (kotlin.math.abs(lastMove) > 6f) lastMove > 0f else y.value > lowest / 2f
                            scope.launch { y.animateTo(if (toBottom) lowest else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
                        },
                        onDragCancel = { scope.launch { y.animateTo(if (y.value > lowest / 2f) lowest else 0f) } },
                        onVerticalDrag = { change, d ->
                            change.consume()
                            lastMove = d
                            scope.launch { y.snapTo((y.value + d).coerceIn(0f, lowest)) }
                        }
                    )
                }
        ) {
            // the video's buttons sit where YouTube puts them, whatever the language
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black).clickable(onClickLabel = vid.title, onClick = onOpen)) {
                    PlayerSurface(player, Modifier.fillMaxSize(), zoom = true, texture = true)
                    Row(Modifier.fillMaxWidth().padding(6.dp)) {
                        DarkRoundBtn(Ic.CLOSE, "إغلاق", onClick = onClose)
                        Spacer(Modifier.weight(1f))
                        DarkRoundBtn(if (playing) Ic.PAUSE else Ic.PLAY, if (playing) "إيقاف مؤقت" else "تشغيل", filled = true) {
                            if (playing) player.pause() else player.play()
                        }
                    }
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (left > 0) Text(
                            fmtDuration(left), style = G.t(13, FontWeight.Medium, Color.White, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        DarkRoundBtn(Ic.CC, if (ccOn) "إخفاء الترجمة" else "إظهار الترجمة", filled = ccOn, onClick = onToggleCc)
                        Spacer(Modifier.width(6.dp))
                        DarkRoundBtn(if (muted) Ic.MUTED else Ic.SOUND, if (muted) "تشغيل الصوت" else "كتم الصوت", onClick = onToggleMute)
                    }
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(G.red))
                }
            }
            Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
                Text(
                    vid.title, style = G.t(15, FontWeight.Medium, line = 1.35f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp).clickable(onClick = onOpen)
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(vid.avatar, vid.channel, 28.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(vid.channel, style = G.t(13, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(cardMeta(vid), style = G.t(12, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBtn(Ic.LIKE, "أعجبني", G.text, 40.dp, 21.dp, filled = liked) {
                        if (!liked) com.ali.mushahad.next.data.Taste.liked(vid)
                        Store.toggleLike(vid.url, vid)
                    }
                    IconBtn(Ic.COMMENT, "التعليقات", G.text, 40.dp, 21.dp, onClick = onOpen)
                    IconBtn(Ic.SAVE, "حفظ", G.text, 40.dp, 21.dp, filled = saved) { Store.toggleSaved(vid) }
                    IconBtn(Ic.MORE_H, "خيارات أخرى", G.text, 40.dp, 22.dp) { AppState.sheetFor.value = vid }
                }
            }
        }
    }
}

/** A white icon in a dark see-through circle, for buttons on top of a video. */
@Composable
private fun DarkRoundBtn(path: String, desc: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x80000000)), contentAlignment = Alignment.Center) {
        IconBtn(path, desc, Color.White, 36.dp, 18.dp, filled = filled, onClick = onClick)
    }
}

/** YouTube's card in place of a video you hid: what happened, «تراجع», and ✕ to clear it. */
@Composable
private fun HiddenCard(n: HiddenNote) {
    Column(
        Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.dp, G.surface2, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (n.channel) "مش هنقترح فيديوهات من «${n.vid.channel}» تاني." else "تمام، مش هنقترح الفيديو ده تاني.",
                style = G.t(15, color = G.text, line = 1.35f), modifier = Modifier.weight(1f).padding(top = 8.dp)
            )
            IconBtn(Ic.CLOSE, "إغلاق", G.text, 40.dp, 20.dp) { dismissHidden() }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "تراجع", style = G.t(14, FontWeight.Medium, G.text, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.surface2).clickable { undoHide() }
                .padding(horizontal = 22.dp, vertical = 9.dp)
        )
    }
}
