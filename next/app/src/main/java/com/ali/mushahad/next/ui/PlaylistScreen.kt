package com.ali.mushahad.next.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.RemotePlaylist
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import kotlinx.coroutines.launch

fun openPlaylist(ref: PlaylistRef) {
    AppState.playlistOpen.value = ref
    AppState.watchOpen.value = false
}

// ------------------------------------------------------------------ playlist page

@Composable
fun PlaylistScreen(ref: PlaylistRef) {
    val scope = rememberCoroutineScope()
    val local = ref.localId?.let { id -> Store.playlists.firstOrNull { it.id == id } }
    val remote = ref.remote

    // YouTube playlist: loaded page by page
    val remoteItems = remember(remote?.url) { mutableStateListOf<Vid>() }
    var next by remember(remote?.url) { mutableStateOf<org.schabi.newpipe.extractor.Page?>(null) }
    var loading by remember(remote?.url) { mutableStateOf(false) }
    var done by remember(remote?.url) { mutableStateOf(false) }
    var failed by remember(remote?.url) { mutableStateOf(false) }
    var remoteCount by remember(remote?.url) { mutableStateOf(remote?.count ?: -1L) }
    val list = rememberLazyListState()

    fun loadMore() {
        val r = remote ?: return
        if (loading || done) return
        loading = true
        scope.launch {
            try {
                val p = Repo.playlist(r.url, next)
                if (p.count >= 0) remoteCount = p.count
                remoteItems.addAll(p.items.filter { n -> remoteItems.none { it.url == n.url } })
                next = p.next
                done = p.next == null
            } catch (e: Exception) {
                failed = true; done = true
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(remote?.url) { if (remote != null) loadMore() }
    LaunchedEffect(list, remote?.url) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (remote != null && last != null && last >= total - 4) loadMore() }
    }

    if (local == null && remote == null) { AppState.playlistOpen.value = null; return }
    val title = local?.name ?: remote!!.name
    val items: List<Vid> = (local?.items ?: remoteItems.toList()).uniq()
    val thumb = items.firstOrNull()?.thumb ?: remote?.thumb ?: ""
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 100.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "head") {
                Box(Modifier.fillMaxWidth()) {
                    // blurred-looking backdrop: the first thumbnail, faded into the background
                    Box(Modifier.fillMaxWidth().height(260.dp)) {
                        if (thumb.isNotBlank()) Img(thumb, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x99000000), Color(0xCC0A0F0D), G.bg))))
                    }
                    Column(Modifier.statusBarsPadding().padding(top = 52.dp, start = 16.dp, end = 16.dp)) {
                        Box(Modifier.fillMaxWidth(0.72f).aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(G.surface2).align(Alignment.CenterHorizontally)) {
                            if (thumb.isNotBlank()) Img(thumb, Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(title, style = G.t(21, FontWeight.Bold, line = 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val count = if (local != null) items.size.toLong() else remoteCount
                        val by = if (local != null) (if (local.sourceUrl.isNotBlank()) "محفوظة من يوتيوب" else "قايمتك") else remote!!.uploader
                        Text(listOf(by, if (count >= 0) "$count فيديو" else "").filter { it.isNotBlank() }.joinToString(" · "), style = G.t(13, color = G.muted))
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BigButton(Ic.PLAY, "تشغيل الكل", primary = true, enabled = items.isNotEmpty(), modifier = Modifier.weight(1f)) {
                                playQueue(items, 0, title)
                            }
                            BigButton(Ic.SHUFFLE, "عشوائي", primary = false, enabled = items.size > 1, modifier = Modifier.weight(1f)) {
                                playQueue(items.shuffled(), 0, title)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        BigButton(Ic.DOWNLOAD, "تنزيل الكل", primary = false, enabled = items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                            AppState.downloadList.value = title to items
                        }
                        if (remote != null) {
                            Spacer(Modifier.height(10.dp))
                            val saved = Store.isPlaylistSaved(remote.url)
                            BigButton(Ic.SAVE, if (saved) "محفوظة عندك ✓" else "احفظها عندي", primary = false, enabled = !saved && items.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Store.createPlaylist(remote.name, sourceUrl = remote.url, items = items)
                            }
                        }
                    }
                }
            }
            if (local != null && items.isEmpty()) {
                item { Text("القايمة فاضية. ضيف فيديوهات من زرار ⋮ أو «حفظ» في أي فيديو.", style = G.t(14, color = G.muted), modifier = Modifier.padding(20.dp)) }
            }
            itemsIndexed(items, key = { _, v -> "p:" + v.url }) { i, v ->
                Row(
                    Modifier.fillMaxWidth().clickable { playQueue(items, i, title) }.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${i + 1}", style = G.t(12, color = G.muted), modifier = Modifier.width(26.dp))
                    Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
                        Img(v.thumb, Modifier.fillMaxSize())
                        DurationBadge(v.duration, v.isLive)
                        WatchedBar(v.url)
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(v.title, style = G.t(13, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(v.channel, style = G.t(11, color = G.muted), maxLines = 1)
                    }
                    if (local != null) {
                        IconBtn(Ic.CLOSE, "شيله من القايمة", G.muted, 36.dp, 18.dp) { Store.removeFromPlaylist(local.id, v.url) }
                    } else {
                        IconBtn(Ic.MORE_V, "خيارات أخرى", G.muted, 36.dp, 18.dp) { AppState.sheetFor.value = v }
                    }
                }
            }
            if (loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) } }
            if (failed && items.isEmpty()) item { Text("معرفناش نفتح القايمة دي. جرّب تاني.", style = G.t(14, color = G.muted), modifier = Modifier.padding(20.dp)) }
        }
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(6.dp)) {
            Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x66000000))) {
                IconBtn(Ic.BACK, "رجوع", Color.White, 40.dp, 22.dp) { AppState.playlistOpen.value = null }
            }
            Spacer(Modifier.weight(1f))
            if (local != null) {
                Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x66000000))) {
                    IconBtn(Ic.MORE_V, "خيارات القايمة", Color.White, 40.dp, 20.dp) { menu = true }
                }
            }
        }
        if (menu && local != null) {
            SimplePanel(onClose = { menu = false }) {
                PanelRow(Ic.EDIT, "تغيير الاسم") { menu = false; renaming = true }
                PanelRow(Ic.NOT_INTERESTED, "مسح القايمة", danger = true) {
                    menu = false
                    AppState.playlistOpen.value = null
                    Store.deletePlaylist(local.id)
                }
            }
        }
        if (renaming && local != null) {
            NameInputPanel("اسم القايمة", local.name, "حفظ", onClose = { renaming = false }) { name ->
                Store.renamePlaylist(local.id, name); renaming = false
            }
        }
    }
}

@Composable
private fun BigButton(icon: String, label: String, primary: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(22.dp)).background(if (primary) G.accent else G.surface2)
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (primary) G.accentInk else G.text
        Icon(Ic.of(icon, filled = icon == Ic.PLAY), null, tint = c.copy(alpha = if (enabled) 1f else .4f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = G.t(14, FontWeight.Bold, c.copy(alpha = if (enabled) 1f else .4f), 1.2f))
    }
}

// ------------------------------------------------------------------ cards (You page / channel tab)

@Composable
fun PlaylistCard(title: String, subtitle: String, thumb: String, count: Int, width: androidx.compose.ui.unit.Dp? = 160.dp, onClick: () -> Unit) {
    Column((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(G.surface2)) {
            if (thumb.isNotBlank()) Img(thumb, Modifier.fillMaxSize())
            // stacked-cards look like YouTube
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ic.of(Ic.PLAYLIST), null, tint = Color.White, modifier = Modifier.size(13.dp))
                if (count >= 0) { Spacer(Modifier.width(4.dp)); Text("$count", style = G.t(11, FontWeight.SemiBold, Color.White, 1.1f)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = G.t(13, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, style = G.t(11, color = G.muted), maxLines = 1)
    }
}

fun remoteCard(p: RemotePlaylist) = PlaylistRef(remote = p)

// ------------------------------------------------------------------ «أضف لقايمة» panel

@Composable
fun AddToPlaylistPanel() {
    val vid = AppState.addToPlaylist.value ?: return
    var creating by remember(vid.url) { mutableStateOf(Store.playlists.isEmpty()) }
    val close = { AppState.addToPlaylist.value = null }
    if (creating) {
        NameInputPanel("قايمة جديدة", "", "إنشاء وإضافة", onClose = { if (Store.playlists.isEmpty()) close() else creating = false }) { name ->
            Store.createPlaylist(name, vid)
            close()
        }
        return
    }
    SimplePanel(onClose = close) {
        Text("حفظ في…", style = G.t(16, FontWeight.Bold), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { Store.toggleSaved(vid) }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CheckBox(Store.isSaved(vid.url))
            Spacer(Modifier.width(14.dp))
            Text("المحفوظة", style = G.t(14), modifier = Modifier.weight(1f))
        }
        Store.playlists.forEach { p ->
            val inIt = p.items.any { it.url == vid.url }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { Store.toggleInPlaylist(p.id, vid) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CheckBox(inIt)
                Spacer(Modifier.width(14.dp))
                Text(p.name, style = G.t(14), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${p.items.size}", style = G.t(12, color = G.muted))
            }
        }
        PanelRow(Ic.PLUS, "قايمة جديدة") { creating = true }
        Text(
            "تم", style = G.t(14, FontWeight.Bold, G.accentInk, 1.2f),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(G.accent)
                .clickable { close() }.padding(vertical = 10.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun CheckBox(on: Boolean) {
    Box(
        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
            .background(if (on) G.accent else Color.Transparent)
            .border(2.dp, if (on) G.accent else G.muted, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) { if (on) Icon(Ic.of(Ic.CHECK), null, tint = G.accentInk, modifier = Modifier.size(15.dp)) }
}

// ------------------------------------------------------------------ small shared panels

@Composable
fun SimplePanel(onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable { onClose() })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 520.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF71C2420))
                .swallowTouches().navigationBarsPadding().padding(top = 8.dp, bottom = 10.dp, start = 8.dp, end = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.muted))
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
fun PanelRow(icon: String, label: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (danger) Color(0xFFFF8A8A) else G.text
        Icon(Ic.of(icon), null, tint = c, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = G.t(14, color = c))
    }
}

@Composable
fun NameInputPanel(title: String, initial: String, action: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable { onClose() })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF71C2420))
                .swallowTouches().navigationBarsPadding().imePadding().padding(16.dp)
        ) {
            Text(title, style = G.t(16, FontWeight.Bold))
            Spacer(Modifier.height(12.dp))
            BasicTextField(
                value = text, onValueChange = { text = it.take(80) }, singleLine = true,
                textStyle = G.t(15), cursorBrush = SolidColor(G.accent),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(G.surface2).padding(horizontal = 14.dp, vertical = 13.dp),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("مثلاً: دروس، كورة، أخبار…", style = G.t(15, color = G.muted))
                    inner()
                }
            )
            Spacer(Modifier.height(12.dp))
            Text(
                action, style = G.t(14, FontWeight.Bold, G.accentInk, 1.2f),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (text.isBlank()) G.surface2 else G.accent)
                    .clickable(enabled = text.isNotBlank()) { onDone(text) }.padding(vertical = 11.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
