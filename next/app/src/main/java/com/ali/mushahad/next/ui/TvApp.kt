package com.ali.mushahad.next.ui

import androidx.compose.foundation.verticalScroll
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
    SEARCH("بحث", Ic.SEARCH), HOME("الرئيسية", Ic.HOME), SUBS("الاشتراكات", Ic.SUBS), LIBRARY("المكتبة", Ic.HISTORY), SETTINGS("الإعدادات", Ic.SETTINGS)
}

private data class TvRowData(val title: String, val vids: List<Vid>, val tall: Boolean = false)

/** The whole TV app: a side rail and rows of big cards, all driven by the remote. */
@Composable
fun TvApp() {
    var section by remember { mutableStateOf(TvSection.HOME) }
    val context = LocalContext.current
    var playing by remember { mutableStateOf<Vid?>(null) }
    var channel by TvPrefs.channel
    val open: (Vid) -> Unit = { playing = it }
    LaunchedEffect(Unit) {
        TvPrefs.load(context)
        Players.autoNextOnEnd = false
        while (true) { delay(30_000); TvPrefs.tickUsage() }
    }

    BackHandler(enabled = playing == null && channel == null && section != TvSection.HOME) { section = TvSection.HOME }
    BackHandler(enabled = playing == null && channel != null) { channel = null }

    Box(Modifier.fillMaxSize().background(G.bg)) {
        Row(Modifier.fillMaxSize()) {
            TvRail(section) { section = it; channel = null }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val ch = channel
                if (ch != null) TvChannel(ch, open)
                else when (section) {
                    TvSection.HOME -> TvHome(open)
                    TvSection.SUBS -> TvSubs(open)
                    TvSection.LIBRARY -> TvLibrary(open)
                    TvSection.SEARCH -> TvSearch(open)
                    TvSection.SETTINGS -> TvSettings()
                }
            }
        }
        playing?.let { v ->
            TvPlayer(v, onClose = { playing = null }, onOpen = { playing = it }, onChannel = { url -> playing = null; channel = url })
        }
        TvPrefs.menuFor.value?.let { v -> TvCardMenu(v, onPlay = { TvPrefs.menuFor.value = null; playing = v }) }
        TvToast(Modifier.align(Alignment.BottomCenter))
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
    var longFired by remember { mutableStateOf(false) }
    Column(
        modifier.width(width)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            // hold OK for the little menu (subscribe / channel / save)
            .onPreviewKeyEvent { e ->
                val k = e.key.nativeKeyCode
                if (k != AKey.KEYCODE_DPAD_CENTER && k != AKey.KEYCODE_ENTER && k != AKey.KEYCODE_NUMPAD_ENTER) return@onPreviewKeyEvent false
                when {
                    e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 1 -> { longFired = true; TvPrefs.menuFor.value = v; true }
                    e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 1 -> true
                    e.type == KeyEventType.KeyUp && longFired -> { longFired = false; true }
                    else -> false
                }
            }
            .clickable(onClickLabel = v.title, onClick = onClick)
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .border(if (focused) 4.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
        ) {
            Img(TvPrefs.thumb(v.thumb), Modifier.fillMaxSize(), tall = tall, hd = !TvPrefs.dataSaver.value)
            if (!tall) DurationBadge(v.duration, v.isLive)
            TvPrefs.resume[v.url]?.let { (pos, dur, _) ->
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x66FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((pos.toFloat() / dur).coerceIn(0f, 1f)).background(G.red))
                }
            }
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
        val cont = TvPrefs.resume.values.map { it.third }.reversed()
        if (cont.isNotEmpty()) out += TvRowData("كمّل المشاهدة", cont)
        if (vids.isNotEmpty()) out += TvRowData("مقترحات لك", vids.take(14))
        entries.filterIsInstance<FeedEntry.Shelf>().forEach { out += TvRowData(it.title, it.vids) }
        if (shorts.size >= 3) out += TvRowData("Shorts", shorts.take(16), tall = true)
        vids.drop(14).chunked(14).forEachIndexed { i, c -> out += TvRowData(if (i == 0) "فيديوهات تانية" else "كمان", c) }
        return out
    }
    LaunchedEffect(Unit) {
        val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Store.loadHome() }
        if (cached != null && cached.entries.isNotEmpty()) rows = build(Repo.withoutMusic(cached.entries), cached.shorts.filterNot(Repo::musicHidden))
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
    var channels by remember { mutableStateOf<List<com.ali.mushahad.next.data.Channel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    fun run() {
        val q = query.trim(); if (q.isEmpty()) return
        TvPrefs.addSearch(q)
        loading = true
        scope.launch {
            try {
                val r = Repo.search(q)
                results = r.videos.filter { !it.isShort }
                channels = r.channels.take(10)
            } catch (_: Exception) { results = emptyList(); channels = emptyList() }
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
        if (results == null && !loading && TvPrefs.searches.isNotEmpty()) {
            Text("عمليات بحث سابقة", style = G.t(20, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 40.dp, top = 28.dp, bottom = 12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 40.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(TvPrefs.searches.toList()) { q -> TvPill(q, Ic.HISTORY) { query = q; run() } }
            }
        }
        val r = results
        when {
            loading -> TvLoading()
            r == null -> {}
            r.isEmpty() -> TvLoading("مفيش نتايج")
            else -> Box(Modifier.weight(1f)) {
                TvRows(r.chunked(8).mapIndexed { i, c -> TvRowData(if (i == 0) "الفيديوهات" else "", c) }, open, header = if (channels.isEmpty()) null else ({
                    Column {
                        Text("القنوات", style = G.t(24, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 40.dp, bottom = 12.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                            items(channels, key = { "ch:" + it.url }) { ch -> TvChannelChip(ch) }
                        }
                    }
                }))
            }
        }
    }
}

// ------------------------------------------------------------------ full-screen player

@Composable
private fun TvPlayer(vid: Vid, onClose: () -> Unit, onOpen: (Vid) -> Unit, onChannel: (String) -> Unit) {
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
    var panel by remember { mutableIntStateOf(0) }       // 0 nothing, 1 the action buttons, 2 settings
    val firstAction = remember { FocusRequester() }
    val nextNow = remember { FocusRequester() }
    LaunchedEffect(panel) {
        delay(60)
        try { when (panel) { 0 -> focus.requestFocus(); 1 -> firstAction.requestFocus(); 3 -> nextNow.requestFocus() } } catch (_: Exception) { }
    }

    var countdown by remember { mutableIntStateOf(-1) }
    LaunchedEffect(vid.url) {
        countdown = -1
        TvPrefs.applyQuality()
        if (Players.nowPlaying.value?.url != vid.url) { Players.clearQueue(); Players.playVid(vid) }
        else if (!player.isPlaying) player.play()
        delay(100); try { focus.requestFocus() } catch (_: Exception) { }
        // carry on where you stopped last time
        val saved = TvPrefs.resume[vid.url]
        if (saved != null) {
            var waited = 0
            while ((player.playbackState != Player.STATE_READY || Players.loadedUrl != vid.url) && waited < 150) { delay(100); waited++ }
            if (Players.loadedUrl == vid.url) { player.seekTo(saved.first); TvPrefs.say("بنكمّل من " + fmtDuration(saved.first / 1000)) }
        }
    }
    // remember where you are every few seconds
    LaunchedEffect(vid.url) {
        while (true) {
            delay(5000)
            val n = Players.nowPlaying.value
            if (n != null && player.duration > 0 && Players.loadedUrl == n.url) TvPrefs.saveResume(n, player.currentPosition, player.duration)
        }
    }
    // at the end: «التالي خلال ٥ ثواني»
    val ended = player.playbackState == Player.STATE_ENDED || (duration > 0 && position >= duration - 300 && !playing && !buffering)
    LaunchedEffect(ended) {
        if (ended && Store.autoplay.value && Players.upNext.value != null) {
            Players.nowPlaying.value?.let { TvPrefs.saveResume(it, duration, duration) }
            panel = 3
            countdown = 5
            while (countdown > 0) { delay(1000); if (panel != 3) { countdown = -1; return@LaunchedEffect }; countdown-- }
            if (panel == 3) { panel = 0; Players.upNext.value?.let { onOpen(it) } }
        }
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
    LaunchedEffect(visible, poke, playing, panel) {
        if (visible && playing && panel == 0) { delay(4500); visible = false }
    }
    LaunchedEffect(seekNote, poke) { if (seekNote.isNotEmpty()) { delay(900); seekNote = "" } }

    BackHandler {
        when {
            panel == 3 -> panel = 0
            panel == 2 -> panel = 0
            panel == 1 -> panel = 0
            visible && playing -> visible = false
            else -> {
                Players.nowPlaying.value?.let { n -> if (player.duration > 0) TvPrefs.saveResume(n, player.currentPosition, player.duration) }
                player.pause(); onClose()
            }
        }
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
                if (panel != 0) {
                    // the buttons / settings have the remote; ▲ from the buttons goes back to the video
                    if (panel == 1 && e.key.nativeKeyCode == AKey.KEYCODE_DPAD_UP) { panel = 0; return@onPreviewKeyEvent true }
                    return@onPreviewKeyEvent false
                }
                when (e.key.nativeKeyCode) {
                    AKey.KEYCODE_DPAD_CENTER, AKey.KEYCODE_ENTER, AKey.KEYCODE_NUMPAD_ENTER,
                    AKey.KEYCODE_MEDIA_PLAY_PAUSE, AKey.KEYCODE_SPACE -> { toggle(); true }
                    AKey.KEYCODE_MEDIA_PLAY -> { player.play(); visible = true; poke++; true }
                    AKey.KEYCODE_MEDIA_PAUSE -> { player.pause(); visible = true; poke++; true }
                    AKey.KEYCODE_DPAD_RIGHT, AKey.KEYCODE_MEDIA_FAST_FORWARD -> { seek(10_000); true }
                    AKey.KEYCODE_DPAD_LEFT, AKey.KEYCODE_MEDIA_REWIND -> { seek(-10_000); true }
                    AKey.KEYCODE_MEDIA_NEXT -> { Players.upNext.value?.let { onOpen(it) }; true }
                    AKey.KEYCODE_DPAD_DOWN -> { visible = true; poke++; panel = 1; true }
                    AKey.KEYCODE_DPAD_UP -> { visible = true; poke++; panel = 2; true }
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

        AnimatedVisibility(visible = visible || !playing || panel != 0, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                        .padding(start = 56.dp, end = 56.dp, top = 120.dp, bottom = 40.dp)
                ) {
                    Column {
                        Text(now.title, style = G.t(30, FontWeight.Bold, line = 1.25f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Players.audioLabel()?.let { Text("الصوت: $it", style = G.t(16, FontWeight.Medium, Color(0xFF3EA6FF))) }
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
                        Spacer(Modifier.height(18.dp))
                        if (panel == 0) {
                            Text("OK: تشغيل / إيقاف    ◀ ▶: ١٠ ثواني    ▲: الجودة والصوت    ▼: اشتراك وخيارات    رجوع: خروج", style = G.t(15, color = Color(0xFF9E9E9E)))
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                val chUrl = now.channelUrl
                                if (chUrl.isNotBlank()) {
                                    val subbed = Store.isSubscribed(chUrl)
                                    TvPill(if (subbed) "مشترك" else "اشتراك", Ic.BELL, Modifier.focusRequester(firstAction), filled = subbed) { toggleSub(now) }
                                    TvPill("الإعدادات", Ic.SETTINGS) { panel = 2 }
                                } else TvPill("الإعدادات", Ic.SETTINGS, Modifier.focusRequester(firstAction)) { panel = 2 }
                                if (now.channelUrl.isNotBlank()) TvPill("القناة", Ic.YOU) { player.pause(); onChannel(now.channelUrl) }
                                Players.upNext.value?.let { nx -> TvPill("التالي", Ic.NEXT) { panel = 0; onOpen(nx) } }
                                val saved = Store.isSaved(now.url)
                                TvPill(if (saved) "محفوظ" else "حفظ", Ic.SAVE, filled = saved) { Store.toggleSaved(now) }
                            }
                        }
                    }
                }
            }
        }
        if (panel == 2) TvPlayerSettings(Modifier.align(Alignment.CenterEnd))
        if (panel == 3) Players.upNext.value?.let { nx ->
            Row(
                Modifier.align(Alignment.BottomEnd).padding(40.dp).width(560.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF0181818)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(200.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) { Img(TvPrefs.thumb(nx.thumb), Modifier.fillMaxSize()) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("التالي خلال $countdown", style = G.t(15, color = G.muted, line = 1.2f))
                    Text(nx.title, style = G.t(18, FontWeight.Bold, line = 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPill("شغّل الآن", Ic.PLAY, Modifier.focusRequester(nextNow), filled = true) { panel = 0; onOpen(nx) }
                        TvPill("إلغاء", Ic.CLOSE) { panel = 0 }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPill(label: String, icon: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        modifier.onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(26.dp))
            .background(if (f) Color.White else Color(0x33FFFFFF)).clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ic.of(icon, filled = filled), null, tint = if (f) Color.Black else Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = G.t(18, FontWeight.Medium, if (f) Color.Black else Color.White, 1.2f))
    }
}

@Composable
private fun TvOption(label: String, value: String = "", selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().onFocusChanged { f = it.isFocused }.clip(RoundedCornerShape(12.dp))
            .background(if (f) Color.White else Color.Transparent).clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (f) Color.Black else Color.White
        Text(if (selected) "✓" else "", style = G.t(18, FontWeight.Bold, c, 1.2f), modifier = Modifier.width(28.dp))
        Text(label, style = G.t(19, FontWeight.Medium, c, 1.2f), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value.isNotBlank()) Text(value, style = G.t(16, color = if (f) Color(0xFF444444) else G.muted, line = 1.2f), maxLines = 1)
    }
}

/** Quality / sound / captions / speed, as a panel on the side of the video. */
@Composable
private fun TvPlayerSettings(modifier: Modifier) {
    var page by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(page) { delay(60); try { first.requestFocus() } catch (_: Exception) { } }
    BackHandler(enabled = page.isNotEmpty()) { page = "" }
    fun capName(c: Players.Caption) = if (c.translated) c.label else c.label + if (c.auto) " (تلقائية)" else ""
    fun spd(x: Float) = (if (x % 1f == 0f) x.toInt().toString() else x.toString()) + "×"
    Column(
        modifier.width(440.dp).fillMaxHeight().background(Color(0xF0181818)).padding(horizontal = 18.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(when (page) { "q" -> "الجودة"; "a" -> "المقطع الصوتي"; "c" -> "الترجمة"; "s" -> "السرعة"; else -> "الإعدادات" },
            style = G.t(24, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 20.dp, bottom = 16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (page) {
                "" -> {
                    item { TvOption("الجودة", Players.chosenQuality.value?.let { "${it}p" } ?: "تلقائي", modifier = Modifier.focusRequester(first)) { page = "q" } }
                    if (Players.audioTracks().size > 1) item { TvOption("المقطع الصوتي", Players.audioLabel() ?: "أصلي") { page = "a" } }
                    item { TvOption("الترجمة", Players.chosenCaption.value?.let { capName(it) } ?: "متوقفة") { page = "c" } }
                    item { TvOption("السرعة", spd(Players.speed.value)) { page = "s" } }
                }
                "q" -> {
                    item { TvOption("تلقائي", selected = Players.chosenQuality.value == null, modifier = Modifier.focusRequester(first)) { Players.setQuality(null); page = "" } }
                    items(Players.qualities()) { q -> TvOption("${q}p", selected = Players.chosenQuality.value == q) { Players.setQuality(q); page = "" } }
                }
                "a" -> {
                    val tracks = Players.audioTracks()
                    itemsIndexed(tracks) { i, t ->
                        val sel = if (Players.chosenAudio.value == null) t.original else t.id == Players.chosenAudio.value
                        TvOption(t.label + if (t.original) " (أصلي)" else "", selected = sel,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) { Players.setAudio(t.id); page = "" }
                    }
                }
                "c" -> {
                    item { TvOption("متوقفة", selected = Players.chosenCaption.value == null, modifier = Modifier.focusRequester(first)) { Players.setCaption(null); page = "" } }
                    items(Players.captions()) { c -> TvOption(capName(c), selected = Players.chosenCaption.value == c) { Players.setCaption(c); page = "" } }
                }
                "s" -> {
                    val all = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                    itemsIndexed(all) { i, x ->
                        TvOption(if (x == 1f) "عادية" else spd(x), selected = Players.speed.value == x,
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) { Players.setSpeed(x); page = "" }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ channel page

@Composable
private fun TvChannel(url: String, open: (Vid) -> Unit) {
    var page by remember(url) { mutableStateOf<Repo.ChannelPage?>(null) }
    var rows by remember(url) { mutableStateOf<List<TvRowData>?>(null) }
    LaunchedEffect(url) {
        try {
            val p = Repo.channel(url)
            page = p
            val out = ArrayList<TvRowData>()
            p.videosTab?.let { h ->
                val v = try { Repo.channelTab(p, h, null, false).items } catch (_: Exception) { emptyList() }
                v.filter { !it.isShort }.chunked(12).forEachIndexed { i, c -> out += TvRowData(if (i == 0) "الفيديوهات" else "فيديوهات أقدم", c) }
            }
            p.shortsTab?.let { h ->
                val v = try { Repo.channelTab(p, h, null, true).items } catch (_: Exception) { emptyList() }
                if (v.isNotEmpty()) out += TvRowData("Shorts", v.take(20), tall = true)
            }
            rows = out
        } catch (_: Exception) { rows = emptyList() }
    }
    val p = page
    val r = rows
    when {
        p == null || r == null -> TvLoading("بنفتح القناة…")
        else -> TvRows(r, open, header = {
            Row(Modifier.padding(horizontal = 40.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.avatar, p.name, 96.dp)
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = G.t(32, FontWeight.Bold, line = 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.subscribers > 0) Text(fmtCount(p.subscribers) + " مشترك", style = G.t(18, color = G.muted))
                }
                val subbed = Store.isSubscribed(p.url)
                TvPill(if (subbed) "مشترك" else "اشتراك", Ic.BELL, filled = subbed) {
                    Store.toggleSubscription(com.ali.mushahad.next.data.Channel(p.url, p.name, p.avatar))
                }
            }
        })
    }
}

// ------------------------------------------------------------------ app settings

@Composable
private fun TvSettings() {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); try { first.requestFocus() } catch (_: Exception) { } }
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 40.dp, vertical = 32.dp)) {
        Text("الإعدادات", style = G.t(30, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(bottom = 20.dp))
        Column(Modifier.fillMaxWidth(0.6f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            fun onOff(b: Boolean) = if (b) "شغّال" else "مقفول"
            TvOption("دبلجة عربية تلقائية", onOff(Store.autoDub.value), modifier = Modifier.focusRequester(first)) { Store.setAutoDub(context, !Store.autoDub.value) }
            TvOption("ترجمة عربية لو مفيش دبلجة", onOff(Store.autoArSubs.value)) { Store.setAutoArSubs(context, !Store.autoArSubs.value) }
            TvOption("تشغيل الفيديو التالي تلقائياً", onOff(Store.autoplay.value)) { Store.setAutoplay(context, !Store.autoplay.value) }
            TvOption("إخفاء فيديوهات المزيكا", onOff(Store.noMusic.value)) { toggleHideMusic(context) }
            Spacer(Modifier.height(14.dp))
            Text("الجودة الافتراضية", style = G.t(20, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
            listOf(360 to "360p  (توفير كبير)", 480 to "480p", 720 to "720p", 1080 to "1080p", 0 to "تلقائي (أعلى جودة)").forEach { (q, label) ->
                TvOption(label, selected = TvPrefs.quality.value == q) { TvPrefs.setQuality(q); TvPrefs.say("الجودة: " + label.substringBefore(" ")) }
            }
            Spacer(Modifier.height(14.dp))
            TvOption("توفير البيانات", onOff(TvPrefs.dataSaver.value) + if (TvPrefs.dataSaver.value) "  (480p كحد أقصى وصور أصغر)" else "") { TvPrefs.setSaver(!TvPrefs.dataSaver.value) }
            LaunchedEffect(Unit) { TvPrefs.tickUsage() }
            TvOption("الاستهلاك الشهر ده", TvPrefs.usageText()) { TvPrefs.tickUsage() }
        }
    }
}


private fun toggleSub(v: Vid) {
    if (v.channelUrl.isBlank()) return
    val was = Store.isSubscribed(v.channelUrl)
    Store.toggleSubscription(com.ali.mushahad.next.data.Channel(v.channelUrl, v.channel, v.avatar))
    TvPrefs.say(if (was) "اتلغى الاشتراك في ${v.channel}" else "تم الاشتراك في ${v.channel}")
}

/** Hold OK on a card: subscribe / open channel / save. */
@Composable
private fun TvCardMenu(v: Vid, onPlay: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler { TvPrefs.menuFor.value = null }
    LaunchedEffect(v.url) { delay(80); try { first.requestFocus() } catch (_: Exception) { } }
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(520.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1E1E1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(v.title, style = G.t(19, FontWeight.Bold, line = 1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
            Text(v.channel, style = G.t(15, color = G.muted), modifier = Modifier.padding(start = 20.dp, bottom = 10.dp))
            if (v.channelUrl.isNotBlank()) {
                val subbed = Store.isSubscribed(v.channelUrl)
                TvOption(if (subbed) "إلغاء الاشتراك في ${v.channel}" else "اشتراك في ${v.channel}", modifier = Modifier.focusRequester(first)) {
                    toggleSub(v); TvPrefs.menuFor.value = null
                }
                TvOption("افتح القناة") { TvPrefs.menuFor.value = null; TvPrefs.channel.value = v.channelUrl }
            }
            TvOption("شغّل", modifier = if (v.channelUrl.isBlank()) Modifier.focusRequester(first) else Modifier) { onPlay() }
            val saved = Store.isSaved(v.url)
            TvOption(if (saved) "شيله من المحفوظات" else "حفظ") {
                Store.toggleSaved(v); TvPrefs.say(if (saved) "اتشال من المحفوظات" else "اتحفظ"); TvPrefs.menuFor.value = null
            }
            if (TvPrefs.resume.containsKey(v.url)) TvOption("شيله من «كمّل المشاهدة»") {
                TvPrefs.saveResume(v, 0, 1); TvPrefs.menuFor.value = null
            }
        }
    }
}

@Composable
private fun TvToast(modifier: Modifier) {
    val t = TvPrefs.toast.value
    LaunchedEffect(t) { if (t != null) { delay(2500); TvPrefs.toast.value = null } }
    AnimatedVisibility(visible = t != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier.padding(bottom = 40.dp)) {
        Text(t ?: "", style = G.t(19, FontWeight.Medium, Color.Black, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(26.dp)).background(Color.White).padding(horizontal = 26.dp, vertical = 14.dp))
    }
}

/** A channel in search results: picture, name and a subscribe button. */
@Composable
private fun TvChannelChip(ch: com.ali.mushahad.next.data.Channel) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(170.dp)) {
        var f by remember { mutableStateOf(false) }
        Box(
            Modifier.size(110.dp).onFocusChanged { f = it.isFocused }.clip(CircleShape)
                .border(if (f) 4.dp else 0.dp, if (f) Color.White else Color.Transparent, CircleShape)
                .clickable { TvPrefs.channel.value = ch.url }
        ) { Avatar(ch.avatar, ch.name, 110.dp) }
        Spacer(Modifier.height(8.dp))
        Text(ch.name, style = G.t(16, FontWeight.Medium, line = 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        val subbed = Store.isSubscribed(ch.url)
        TvPill(if (subbed) "مشترك" else "اشتراك", Ic.BELL, filled = subbed) {
            Store.toggleSubscription(ch)
            TvPrefs.say(if (subbed) "اتلغى الاشتراك في ${ch.name}" else "تم الاشتراك في ${ch.name}")
        }
    }
}
