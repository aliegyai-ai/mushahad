package com.ali.mushahad.next.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.ali.mushahad.next.data.FeedEntry
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import com.ali.mushahad.next.player.Players
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** True when the app runs on Google TV / Android TV. */
fun isTv(context: android.content.Context): Boolean =
    (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)

private enum class TvSection(val label: String, val icon: String) {
    SEARCH("بحث", Ic.SEARCH), HOME("الرئيسية", Ic.HOME), SUBS("الاشتراكات", Ic.SUBS), LIBRARY("المكتبة", Ic.HISTORY)
}

private data class TvRowData(val title: String, val vids: List<Vid>, val tall: Boolean = false)

/** The whole TV app: a side rail and rows of big cards, all driven by the remote. */
@Composable
fun TvApp() {
    var section by remember { mutableStateOf(TvSection.HOME) }
    var playing by remember { mutableStateOf<Vid?>(null) }
    val open: (Vid) -> Unit = { playing = it }

    BackHandler(enabled = playing == null && section != TvSection.HOME) { section = TvSection.HOME }

    Box(Modifier.fillMaxSize().background(G.bg)) {
        Row(Modifier.fillMaxSize()) {
            TvRail(section) { section = it }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (section) {
                    TvSection.HOME -> TvHome(open)
                    TvSection.SUBS -> TvSubs(open)
                    TvSection.LIBRARY -> TvLibrary(open)
                    TvSection.SEARCH -> TvSearch(open)
                }
            }
        }
        playing?.let { v -> TvPlayer(v, onClose = { playing = null }, onOpen = { playing = it }) }
    }
}

// ------------------------------------------------------------------ side rail

@Composable
private fun TvRail(current: TvSection, onPick: (TvSection) -> Unit) {
    var focusedCount by remember { mutableIntStateOf(0) }
    val open = focusedCount > 0
    val width by animateDpAsState(if (open) 220.dp else 84.dp, label = "rail")
    Column(
        Modifier.width(width).fillMaxHeight().background(if (open) Color(0xFF1A1A1A) else G.bg).padding(vertical = 28.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.padding(start = 10.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(34.dp).height(24.dp).clip(RoundedCornerShape(7.dp)).background(G.red), contentAlignment = Alignment.Center) {
                Icon(Ic.of(Ic.PLAY, filled = true), null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
            if (open) {
                Spacer(Modifier.width(8.dp))
                Text("مُشاهَد", style = G.t(22, FontWeight.Bold, line = 1.1f))
            }
        }
        TvSection.entries.forEach { s ->
            var f by remember { mutableStateOf(false) }
            val on = s == current
            Row(
                Modifier.fillMaxWidth().height(52.dp)
                    .onFocusChanged { st -> if (st.isFocused != f) { f = st.isFocused; focusedCount += if (st.isFocused) 1 else -1 } }
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (f) Color.White else if (on) Color(0xFF2E2E2E) else Color.Transparent)
                    .clickable { onPick(s) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tint = if (f) Color.Black else Color.White
                Icon(Ic.of(s.icon, filled = on && s != TvSection.SEARCH && s != TvSection.LIBRARY), s.label, tint = tint, modifier = Modifier.size(26.dp))
                if (open) {
                    Spacer(Modifier.width(16.dp))
                    Text(s.label, style = G.t(18, FontWeight.Medium, tint, 1.2f), maxLines = 1)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ cards & rows

@Composable
private fun TvCard(v: Vid, width: Dp, tall: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "card")
    Column(
        modifier.width(width)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClickLabel = v.title, onClick = onClick)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .border(if (focused) 4.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
        ) {
            Img(v.thumb, Modifier.fillMaxSize())
            if (!tall) DurationBadge(v.duration, v.isLive)
        }
        Spacer(Modifier.height(10.dp))
        Text(v.title, style = G.t(17, FontWeight.Medium, if (focused) Color.White else Color(0xFFDDDDDD), 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!tall) {
            Spacer(Modifier.height(4.dp))
            Text(v.channel, style = G.t(14, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(cardMeta(v), style = G.t(14, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TvRows(rows: List<TvRowData>, open: (Vid) -> Unit, header: (@Composable () -> Unit)? = null) {
    val first = remember { FocusRequester() }
    LaunchedEffect(rows.isNotEmpty()) {
        if (rows.isNotEmpty()) { delay(150); try { first.requestFocus() } catch (_: Exception) { } }
    }
    LazyColumn(contentPadding = PaddingValues(top = 28.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(30.dp)) {
        if (header != null) item(key = "header") { header() }
        itemsIndexed(rows, key = { i, r -> "row:$i:" + r.title }) { ri, r ->
            Column {
                Text(r.title, style = G.t(24, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 40.dp, bottom = 14.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    itemsIndexed(r.vids, key = { _, v -> "c:" + v.url }) { ci, v ->
                        TvCard(
                            v, if (r.tall) 190.dp else 330.dp, r.tall, onClick = { open(v) },
                            modifier = if (ri == 0 && ci == 0) Modifier.focusRequester(first) else Modifier
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLoading(text: String = "") {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = Color.White)
        if (text.isNotBlank()) { Spacer(Modifier.height(16.dp)); Text(text, style = G.t(18, color = G.muted)) }
    }
}

// ------------------------------------------------------------------ sections

@Composable
private fun TvHome(open: (Vid) -> Unit) {
    var rows by remember { mutableStateOf<List<TvRowData>?>(null) }
    fun build(entries: List<FeedEntry>, shorts: List<Vid>): List<TvRowData> {
        val vids = entries.filterIsInstance<FeedEntry.Video>().map { it.vid }.filter { !it.isShort }
        val out = ArrayList<TvRowData>()
        if (vids.isNotEmpty()) out += TvRowData("مقترحات لك", vids.take(14))
        entries.filterIsInstance<FeedEntry.Shelf>().forEach { out += TvRowData(it.title, it.vids) }
        if (shorts.size >= 3) out += TvRowData("Shorts", shorts.take(16), tall = true)
        vids.drop(14).chunked(14).forEachIndexed { i, c -> out += TvRowData(if (i == 0) "فيديوهات تانية" else "كمان", c) }
        return out
    }
    LaunchedEffect(Unit) {
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Store.loadHome() }
        if (cached != null && cached.entries.isNotEmpty()) rows = build(cached.entries, cached.shorts)
        try {
            val home = Repo.home()
            AppState.homeEntries.value = home.entries
            AppState.homeShorts.value = home.shorts
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Store.saveHome(home.entries, home.shorts) }
            if (rows == null) rows = build(home.entries, home.shorts)
        } catch (_: Exception) { if (rows == null) rows = emptyList() }
    }
    val r = rows
    when {
        r == null -> TvLoading("بنجهّز الرئيسية…")
        r.isEmpty() -> TvLoading("مفيش فيديوهات. اتأكد من النت.")
        else -> TvRows(r, open)
    }
}

@Composable
private fun TvSubs(open: (Vid) -> Unit) {
    var rows by remember { mutableStateOf<List<TvRowData>?>(null) }
    LaunchedEffect(Unit) {
        if (Store.subscriptions.isEmpty()) { rows = emptyList(); return@LaunchedEffect }
        val feed = try { Repo.subscriptionsFeed() } catch (_: Exception) { emptyList() }
        val sorted = feed.uniq().sortedByDescending { it.published }
        val out = ArrayList<TvRowData>()
        if (sorted.isNotEmpty()) out += TvRowData("الأحدث", sorted.take(20))
        sorted.groupBy { Store.channelKey(it.channelUrl) }.values
            .sortedByDescending { l -> l.maxOf { it.published } }
            .take(25)
            .forEach { l -> out += TvRowData(l.first().channel, l) }
        rows = out
    }
    val r = rows
    when {
        r == null -> TvLoading("بنجيب فيديوهات قنواتك…")
        r.isEmpty() -> TvLoading("لسه مش مشترك في قنوات. اشترك من الموبايل.")
        else -> TvRows(r, open)
    }
}

@Composable
private fun TvLibrary(open: (Vid) -> Unit) {
    val rows = buildList {
        val h = Store.history.toList().filter { !it.isShort }.take(30)
        if (h.isNotEmpty()) add(TvRowData("السجل", h))
        val s = Store.saved.toList()
        if (s.isNotEmpty()) add(TvRowData("المحفوظات", s))
    }
    if (rows.isEmpty()) TvLoading("المكتبة فاضية لسه") else TvRows(rows, open)
}

@Composable
private fun TvSearch(open: (Vid) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Vid>?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    fun run() {
        val q = query.trim(); if (q.isEmpty()) return
        loading = true
        scope.launch {
            results = try { Repo.search(q).videos.filter { !it.isShort } } catch (_: Exception) { emptyList() }
            loading = false
        }
    }
    LaunchedEffect(Unit) { delay(150); try { field.requestFocus() } catch (_: Exception) { } }
    Column(Modifier.fillMaxSize()) {
        var focused by remember { mutableStateOf(false) }
        Row(
            Modifier.padding(start = 40.dp, top = 32.dp, end = 40.dp).fillMaxWidth(0.7f).height(64.dp)
                .clip(RoundedCornerShape(32.dp)).background(Color(0xFF272727))
                .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(32.dp))
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Ic.of(Ic.SEARCH), null, tint = Color.White, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("ابحث في مُشاهَد (اضغط OK للكتابة أو الميكروفون)", style = G.t(19, color = G.muted))
                BasicTextField(
                    query, { query = it },
                    textStyle = G.t(21, color = Color.White), singleLine = true, cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { run() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { focused = it.isFocused }
                )
            }
        }
        val r = results
        when {
            loading -> TvLoading()
            r == null -> {}
            r.isEmpty() -> TvLoading("مفيش نتايج")
            else -> Box(Modifier.weight(1f)) {
                TvRows(r.chunked(8).mapIndexed { i, c -> TvRowData(if (i == 0) "النتايج" else "", c) }, open)
            }
        }
    }
}

// ------------------------------------------------------------------ full-screen player

@Composable
private fun TvPlayer(vid: Vid, onClose: () -> Unit, onOpen: (Vid) -> Unit) {
    val context = LocalContext.current
    val player = remember { Players.main(context) }
    var visible by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var seekNote by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val now = Players.nowPlaying.value ?: vid

    LaunchedEffect(vid.url) {
        if (Players.nowPlaying.value?.url != vid.url) { Players.clearQueue(); Players.playVid(vid) }
        else if (!player.isPlaying) player.play()
        delay(100); try { focus.requestFocus() } catch (_: Exception) { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            playing = player.isPlaying
            buffering = player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(250)
        }
    }
    LaunchedEffect(visible, poke, playing) {
        if (visible && playing) { delay(4500); visible = false }
    }
    LaunchedEffect(seekNote, poke) { if (seekNote.isNotEmpty()) { delay(900); seekNote = "" } }

    BackHandler {
        if (visible && playing) visible = false
        else { player.pause(); onClose() }
    }

    fun seek(ms: Long) {
        player.seekTo((player.currentPosition + ms).coerceIn(0, player.duration.coerceAtLeast(0)))
        seekNote = if (ms > 0) "+10 ثواني" else "-10 ثواني"
        visible = true; poke++
    }
    fun toggle() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.isPlaying) player.pause() else { player.prepare(); player.play() }
        visible = true; poke++
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.nativeKeyCode) {
                    AKey.KEYCODE_DPAD_CENTER, AKey.KEYCODE_ENTER, AKey.KEYCODE_NUMPAD_ENTER,
                    AKey.KEYCODE_MEDIA_PLAY_PAUSE, AKey.KEYCODE_SPACE -> { toggle(); true }
                    AKey.KEYCODE_MEDIA_PLAY -> { player.play(); visible = true; poke++; true }
                    AKey.KEYCODE_MEDIA_PAUSE -> { player.pause(); visible = true; poke++; true }
                    AKey.KEYCODE_DPAD_RIGHT, AKey.KEYCODE_MEDIA_FAST_FORWARD -> { seek(10_000); true }
                    AKey.KEYCODE_DPAD_LEFT, AKey.KEYCODE_MEDIA_REWIND -> { seek(-10_000); true }
                    AKey.KEYCODE_MEDIA_NEXT -> { Players.upNext.value?.let { onOpen(it) }; true }
                    AKey.KEYCODE_DPAD_UP, AKey.KEYCODE_DPAD_DOWN -> { visible = true; poke++; true }
                    else -> false
                }
            }
    ) {
        PlayerSurface(player, Modifier.fillMaxSize())

        if (buffering) CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.align(Alignment.Center).size(64.dp))
        Players.mainError.value?.let {
            Text(it, style = G.t(22, FontWeight.Medium), modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color(0xCC000000)).padding(24.dp))
        }
        if (seekNote.isNotEmpty()) {
            Text(seekNote, style = G.t(24, FontWeight.Bold, Color.White, 1.2f),
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(40.dp)).background(Color(0x99000000)).padding(horizontal = 28.dp, vertical = 14.dp))
        }

        AnimatedVisibility(visible = visible || !playing, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                        .padding(start = 56.dp, end = 56.dp, top = 120.dp, bottom = 40.dp)
                ) {
                    Column {
                        Text(now.title, style = G.t(30, FontWeight.Bold, line = 1.25f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Text(now.channel, style = G.t(19, color = Color(0xFFCCCCCC)), maxLines = 1)
                        Spacer(Modifier.height(22.dp))
                        // progress drawn left-to-right, like the video itself
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Ic.of(if (playing) Ic.PAUSE else Ic.PLAY, filled = true), null, tint = Color.White, modifier = Modifier.size(34.dp))
                                Spacer(Modifier.width(18.dp))
                                Text(fmtDuration(position / 1000), style = G.t(18, FontWeight.Medium, line = 1.2f))
                                Spacer(Modifier.width(14.dp))
                                val frac = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
                                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x55FFFFFF))) {
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(G.red))
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(fmtDuration(duration / 1000), style = G.t(18, FontWeight.Medium, line = 1.2f))
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("OK: تشغيل / إيقاف   ◀ ▶: ١٠ ثواني   رجوع: خروج", style = G.t(15, color = Color(0xFF9E9E9E)))
                    }
                }
            }
        }
    }
}
