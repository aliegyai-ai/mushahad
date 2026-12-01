package com.ali.mushahad.next.ui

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

fun openVideo(vid: Vid) {
    // a video opened on its own leaves any playlist that was playing
    if (Players.queue.value.none { it.url == vid.url }) Players.clearQueue()
    else Players.queueIndex.value = Players.queue.value.indexOfFirst { it.url == vid.url }
    if (Players.nowPlaying.value?.url != vid.url) Players.nowPlaying.value = vid
    AppState.watchOpen.value = true
    AppState.searchOpen.value = false
}

/** Plays a list one video after another, starting at [start]. */
fun playQueue(list: List<Vid>, start: Int, name: String) {
    val l = list.uniq()
    if (l.isEmpty()) return
    val i = start.coerceIn(0, l.size - 1)
    Players.setQueue(l, i, name)
    if (Players.nowPlaying.value?.url != l[i].url) Players.nowPlaying.value = l[i]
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
    val loading by AppState.homeLoading
    val listState = rememberLazyListState()

    var pending by remember { mutableStateOf<Repo.Home?>(null) }

    fun show(home: Repo.Home) {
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
                    AppState.homeEntries.value = cached.entries
                    AppState.homeShorts.value = cached.shorts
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
    val previewPlayer = remember { Players.preview(context) }
    val watchOpen by AppState.watchOpen
    LaunchedEffect(entries) {
        var job: Job? = null
        snapshotFlow {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo
                .filter { it.key is String && (it.key as String).startsWith("v:") }
                .minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }
                ?.key as? String
        }.distinctUntilChanged().debounce(700).collect { key ->
            job?.cancel()
            previewReady = false
            previewPlayer.stop()
            val url = key?.removePrefix("v:")
            previewUrl = url
            val allowed = !Store.previewOnWifiOnly.value || Players.isOnUnmeteredNetwork(context)
            if (url != null && allowed && !AppState.watchOpen.value) {
                job = launch {
                    try {
                        val info = Repo.streamInfo(url)
                        val src = Players.mediaSource(info, lightweight = true) ?: return@launch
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
    LaunchedEffect(watchOpen) { if (watchOpen) { previewPlayer.stop(); previewReady = false } }

    Column(Modifier.fillMaxSize()) {
        HomeHeader()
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
                LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item(key = "chips") { Chips() }
                    if (Store.subscriptions.isEmpty() && Store.history.isEmpty()) {
                        item(key = "import") { ImportHint() }
                    }
                    itemsIndexed(entries, key = { i, e -> if (e is FeedEntry.Video) "v:" + e.vid.url else "s:$i" }) { _, e ->
                        when (e) {
                            is FeedEntry.Video -> VideoCard(
                                e.vid,
                                previewing = previewUrl == e.vid.url && previewReady,
                                previewPlayer = previewPlayer,
                                muted = muted,
                                onToggleMute = {
                                    muted = !muted
                                    previewPlayer.volume = if (muted) 0f else 1f
                                }
                            )
                            is FeedEntry.Shorts -> ShortsGrid(e.shorts)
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
private fun HomeHeader() {
    Column(Modifier.fillMaxWidth().background(G.bar).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).background(G.accent), contentAlignment = Alignment.Center) {
                Icon(Ic.of(Ic.PLAY, filled = true), null, tint = G.accentInk, modifier = Modifier.size(11.dp))
            }
            Spacer(Modifier.width(7.dp))
            Text("مُشاهَد", style = G.t(19, FontWeight.Bold, line = 1.2f))
            Spacer(Modifier.weight(1f))
            IconBtn(Ic.SEARCH, "بحث") { AppState.searchOpen.value = true }
            IconBtn(Ic.BELL, "الإشعارات") { AppState.tab.value = Tab.SUBS }
        }
    }
}

@Composable
private fun Chips() {
    val chips = listOf("الكل", "Shorts", "من اشتراكاتي", "شاهدتها مؤخراً")
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(chips) { i, label ->
            val active = i == 0
            Text(
                label,
                style = G.t(12, FontWeight.SemiBold, if (active) G.accentInk else G.text, 1.2f),
                modifier = Modifier.clip(RoundedCornerShape(16.dp))
                    .background(if (active) G.accent else G.surface2)
                    .clickable {
                        when (i) {
                            1 -> AppState.openShorts(AppState.homeShorts.value, 0)
                            2 -> AppState.tab.value = Tab.SUBS
                            3 -> AppState.tab.value = Tab.YOU
                        }
                    }
                    .padding(horizontal = 13.dp, vertical = 7.dp)
            )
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
    muted: Boolean = true,
    onToggleMute: () -> Unit = {}
) {
    val liked = Store.liked.contains(vid.url)
    val saved = Store.isSaved(vid.url)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)).background(G.surface)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable(onClickLabel = vid.title) { openVideo(vid) }) {
            Img(vid.thumb, Modifier.fillMaxSize())
            if (previewing && previewPlayer != null) {
                PlayerSurface(previewPlayer, Modifier.fillMaxSize(), zoom = true, texture = true)
                Column(Modifier.align(Alignment.TopStart).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x80000000))) {
                        IconBtn(if (muted) Ic.MUTED else Ic.SOUND, if (muted) "تشغيل الصوت" else "كتم الصوت", Color.White, 38.dp, 18.dp, onClick = onToggleMute)
                    }
                }
            }
            DurationBadge(vid.duration, vid.isLive)
        }
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
            Text(
                vid.title, style = G.t(15, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp).clickable { openVideo(vid) }
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(vid.avatar, vid.channel, 34.dp, Modifier.clip(CircleShape).clickable { openChannel(com.ali.mushahad.next.data.Channel(vid.channelUrl, vid.channel, vid.avatar)) })
                Column(Modifier.weight(1f).padding(horizontal = 8.dp).clickable { openChannel(com.ali.mushahad.next.data.Channel(vid.channelUrl, vid.channel, vid.avatar)) }) {
                    Text(vid.channel, style = G.t(13, FontWeight.Medium, G.text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(metaLine(vid), style = G.t(11, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconBtn(Ic.LIKE, "أعجبني", if (liked) G.accent else G.text2, 40.dp, 20.dp) { Store.toggleLike(vid.url) }
                IconBtn(Ic.COMMENT, "التعليقات", G.text2, 40.dp, 20.dp) { openVideo(vid) }
                IconBtn(Ic.SAVE, "حفظ", if (saved) G.accent else G.text2, 40.dp, 20.dp) { Store.toggleSaved(vid) }
                IconBtn(Ic.MORE_H, "خيارات أخرى", G.text2, 40.dp, 20.dp) { AppState.sheetFor.value = vid }
            }
        }
    }
}

@Composable
fun ShortsGrid(shorts: List<Vid>) {
    val all = AppState.homeShorts.value
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0x09FFFFFF)).padding(vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.of(Ic.SHORTS), null, tint = G.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shorts", style = G.t(18, FontWeight.Bold, line = 1.2f))
            Spacer(Modifier.weight(1f))
            Text(
                "عرض الكل", style = G.t(12, FontWeight.SemiBold, line = 1.2f),
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(G.surface2)
                    .clickable { AppState.openShorts(all.ifEmpty { shorts }, all.indexOf(shorts.first()).coerceAtLeast(0)) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        shorts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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

@Composable
private fun ShortTile(s: Vid, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.aspectRatio(0.57f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = s.title, onClick = onClick)) {
        Img(s.thumb, Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB8000000))))
                .padding(start = 10.dp, end = 10.dp, top = 40.dp, bottom = 10.dp)
        ) {
            Column {
                Text(s.title, style = G.t(13, FontWeight.SemiBold, Color.White, 1.35f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (s.views >= 0) Text(fmtViews(s.views), style = G.t(11, color = Color(0xFFCFD8D3)))
            }
        }
    }
}
