package com.ali.mushahad.next.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.Channel
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import kotlinx.coroutines.launch

/** Opens a channel page on top of whatever is showing (the video keeps playing in the mini player). */
fun openChannel(ch: Channel) {
    if (ch.url.isBlank()) return
    AppState.channelOpen.value = ch
    AppState.watchOpen.value = false
    // these pages are drawn over the channel page (search results stay open under it)
    AppState.playlistOpen.value = null
    AppState.downloadsOpen.value = false
    AppState.libraryOpen.value = null
    AppState.exploreOpen.value = null
}

private class TabState {
    val items = mutableStateListOf<Vid>()
    var next by mutableStateOf<org.schabi.newpipe.extractor.Page?>(null)
    var loading by mutableStateOf(false)
    var started by mutableStateOf(false)
    var done by mutableStateOf(false)
    var failed by mutableStateOf(false)
}

@Composable
fun ChannelScreen(start: Channel) {
    val scope = rememberCoroutineScope()
    var page by remember(start.url) { mutableStateOf<Repo.ChannelPage?>(null) }
    var error by remember(start.url) { mutableStateOf(false) }
    var tab by remember(start.url) { mutableStateOf(0) } // 0 videos, 1 shorts
    val videos = remember(start.url) { TabState() }
    val shorts = remember(start.url) { TabState() }
    val lists = remember(start.url) { mutableStateListOf<com.ali.mushahad.next.data.RemotePlaylist>() }
    var listsNext by remember(start.url) { mutableStateOf<org.schabi.newpipe.extractor.Page?>(null) }
    var listsLoading by remember(start.url) { mutableStateOf(false) }
    var listsStarted by remember(start.url) { mutableStateOf(false) }
    var listsDone by remember(start.url) { mutableStateOf(false) }

    fun loadLists() {
        val h = page?.playlistsTab ?: run { listsDone = true; return }
        if (listsLoading || listsDone) return
        listsLoading = true; listsStarted = true
        scope.launch {
            try {
                val r = Repo.channelPlaylists(h, listsNext)
                lists.addAll(r.items.filter { n -> lists.none { it.url == n.url } })
                listsNext = r.next
                listsDone = r.next == null
            } catch (_: Exception) { listsDone = true } finally { listsLoading = false }
        }
    }
    val grid = rememberLazyGridState()

    fun loadMore(s: TabState, isShorts: Boolean) {
        val p = page ?: return
        val handler = (if (isShorts) p.shortsTab else p.videosTab) ?: run { s.done = true; return }
        if (s.loading || s.done) return
        s.loading = true
        s.started = true
        scope.launch {
            try {
                val r = Repo.channelTab(p, handler, s.next, isShorts)
                s.items.addAll(r.items.filter { n -> s.items.none { it.url == n.url } })
                s.next = r.next
                s.done = r.next == null
            } catch (e: Exception) {
                s.failed = true
                s.done = true
            } finally {
                s.loading = false
            }
        }
    }

    LaunchedEffect(start.url) {
        try {
            page = Repo.channel(start.url)
            loadMore(videos, false)
        } catch (e: Exception) {
            error = true
        }
    }
    LaunchedEffect(tab, page) {
        if (page == null) return@LaunchedEffect
        if (tab == 2) { if (!listsStarted) loadLists(); return@LaunchedEffect }
        val s = if (tab == 0) videos else shorts
        if (!s.started) loadMore(s, tab == 1)
    }
    // load the next page when you get near the end
    LaunchedEffect(grid, tab) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index to grid.layoutInfo.totalItemsCount }
            .collect { (last, total) ->
                if (last != null && total > 0 && last >= total - 4) {
                    if (tab == 2) loadLists() else loadMore(if (tab == 0) videos else shorts, tab == 1)
                }
            }
    }

    val p = page
    val ch = Channel(p?.url ?: start.url, p?.name ?: start.name, p?.avatar?.ifBlank { null } ?: start.avatar)
    val current = if (tab == 0) videos else shorts

    Box(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = grid,
            contentPadding = PaddingValues(bottom = 90.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(if (tab == 0) 12.dp else 4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(3) }, key = "header") { Header(ch, p) }
            item(span = { GridItemSpan(3) }, key = "tabs") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabChip("الفيديوهات", tab == 0) { tab = 0 }
                    if (p == null || p.shortsTab != null) TabChip("Shorts", tab == 1) { tab = 1 }
                    if (p != null && p.playlistsTab != null) TabChip("قوايم التشغيل", tab == 2) { tab = 2 }
                }
            }
            if (error) {
                item(span = { GridItemSpan(3) }) {
                    Text("معرفناش نفتح القناة دي. اتأكد من النت وجرّب تاني.", style = G.t(14, color = G.muted), modifier = Modifier.padding(24.dp))
                }
            }
            if (tab == 2) {
                itemsIndexed(lists.toList().distinctBy { it.url }, key = { _, l -> "l:" + l.url }, span = { _, _ -> GridItemSpan(3) }) { _, l ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).clickable { openPlaylist(PlaylistRef(remote = l)) }) {
                        PlaylistCard("", "", l.thumb, l.count.toInt(), width = 160.dp) { openPlaylist(PlaylistRef(remote = l)) }
                        Column(Modifier.weight(1f).padding(start = 10.dp, top = 4.dp)) {
                            Text(l.name, style = G.t(14, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (l.count >= 0) Text("${l.count} فيديو", style = G.t(12, color = G.muted))
                        }
                    }
                }
                if (listsLoading) item(span = { GridItemSpan(3) }) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
                } else if (listsStarted && lists.isEmpty()) item(span = { GridItemSpan(3) }) {
                    Text("القناة دي معندهاش قوايم تشغيل.", style = G.t(14, color = G.muted), modifier = Modifier.padding(24.dp))
                }
            } else if (tab == 0) {
                itemsIndexed(current.items.toList().uniq(), key = { _, v -> "v:" + v.url }, span = { _, _ -> GridItemSpan(3) }) { _, v ->
                    Box(Modifier.padding(horizontal = 12.dp)) { RelatedRow(v) }
                }
            } else {
                itemsIndexed(current.items.toList().uniq(), key = { _, v -> "s:" + v.url }) { i, v ->
                    Box(
                        Modifier.aspectRatio(0.56f).clip(RoundedCornerShape(10.dp))
                            .clickable {
                                AppState.openShorts(current.items.toList().uniq(), i)
                            }
                    ) {
                        Img(v.thumb, Modifier.fillMaxSize())
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB0000000)))))
                        Column(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                            Text(v.title, style = G.t(11, FontWeight.SemiBold, Color.White, 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (v.views >= 0) Text(fmtViews(v.views), style = G.t(10, color = Color(0xFFCFD8D3)))
                        }
                    }
                }
            }
            if (tab != 2 && (current.loading || (page == null && !error))) {
                item(span = { GridItemSpan(3) }) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
                }
            } else if (tab != 2 && current.started && current.items.isEmpty()) {
                item(span = { GridItemSpan(3) }) {
                    Text(if (current.failed) "معرفناش نجيب الفيديوهات. جرّب تاني." else "مفيش حاجة هنا لسه.", style = G.t(14, color = G.muted), modifier = Modifier.padding(24.dp))
                }
            }
        }
        // back button over the banner
        Box(Modifier.statusBarsPadding().padding(6.dp).clip(CircleShape).background(Color(0x66000000))) {
            IconBtn(Ic.BACK, "رجوع", Color.White, 40.dp, 22.dp) { AppState.channelOpen.value = null }
        }
    }
}

@Composable
private fun Header(ch: Channel, p: Repo.ChannelPage?) {
    val subscribed = Store.isSubscribed(ch.url)
    val btnColor by animateColorAsState(if (subscribed) G.surface2 else G.accent, tween(220), label = "sub")
    var showAbout by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 5f).background(G.surface2)) {
            if (!p?.banner.isNullOrBlank()) Img(p!!.banner, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x55000000), Color.Transparent, G.bg))))
        }
        Column(Modifier.fillMaxWidth().offset(y = (-26).dp).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(84.dp).clip(CircleShape).border(3.dp, G.bg, CircleShape)) {
                Avatar(ch.avatar, ch.name, 84.dp)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.name, style = G.t(20, FontWeight.Bold, line = 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (p?.verified == true) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(16.dp).clip(CircleShape).background(G.muted), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(Ic.of(Ic.CHECK), "موثّقة", tint = G.bg, modifier = Modifier.size(11.dp))
                    }
                }
            }
            if (p != null && p.subscribers > 0) {
                Text(fmtCount(p.subscribers) + " مشترك", style = G.t(13, color = G.muted))
            }
            if (!p?.description.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    p!!.description, style = G.t(12, color = G.text2, line = 1.5f),
                    maxLines = if (showAbout) 30 else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { showAbout = !showAbout }
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (subscribed) "مشترك ✓" else "اشترك",
                style = G.t(14, FontWeight.Bold, if (subscribed) G.text else G.accentInk, 1.2f),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(btnColor)
                    .clickable { Store.toggleSubscription(ch) }.padding(vertical = 11.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun TabChip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) G.accent else G.surface2, tween(200), label = "chip")
    Text(
        label,
        style = G.t(13, FontWeight.SemiBold, if (active) G.accentInk else G.text, 1.2f),
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
