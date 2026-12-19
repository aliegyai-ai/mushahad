package com.ali.mushahad.next.ui

import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.player.Players

@Composable
fun MushahadApp(landscape: MutableState<Boolean>) {
    val tab by AppState.tab
    val searchOpen by AppState.searchOpen
    val watchOpen by AppState.watchOpen
    val nowPlaying by Players.nowPlaying
    val sheetFor by AppState.sheetFor
    val isLandscape by landscape

    val playerMenu by AppState.playerMenu
    val channelOpen by AppState.channelOpen
    val playlistOpen by AppState.playlistOpen
    val addTo by AppState.addToPlaylist
    val dlFor by AppState.downloadFor
    val dlList by AppState.downloadList
    val downloadsOpen by AppState.downloadsOpen
    val settingsOpen by AppState.settingsOpen
    val libraryOpen by AppState.libraryOpen
    val exploreOpen by AppState.exploreOpen
    BackHandler(enabled = playerMenu || addTo != null || dlFor != null || dlList != null || sheetFor != null || watchOpen || settingsOpen || libraryOpen != null || exploreOpen != null || downloadsOpen || playlistOpen != null || channelOpen != null || searchOpen || tab != Tab.HOME) {
        when {
            playerMenu -> AppState.playerMenu.value = false
            addTo != null -> AppState.addToPlaylist.value = null
            dlFor != null -> AppState.downloadFor.value = null
            dlList != null -> AppState.downloadList.value = null
            sheetFor != null -> AppState.sheetFor.value = null
            watchOpen -> AppState.watchOpen.value = false
            settingsOpen -> AppState.settingsOpen.value = false
            libraryOpen != null -> AppState.libraryOpen.value = null
            exploreOpen != null -> AppState.exploreOpen.value = null
            downloadsOpen -> AppState.downloadsOpen.value = false
            playlistOpen != null -> AppState.playlistOpen.value = null
            channelOpen != null -> AppState.channelOpen.value = null
            searchOpen -> AppState.searchOpen.value = false
            else -> AppState.tab.value = Tab.HOME
        }
    }

    // floating PiP window: just the video
    if (com.ali.mushahad.next.MainActivity.inPip.value && nowPlaying != null) {
        val ctx = LocalContext.current
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PlayerSurface(remember { Players.main(ctx) }, Modifier.fillMaxSize())
        }
        return
    }

    Box(Modifier.fillMaxSize().background(G.bg)) {
        Column(Modifier.fillMaxSize()) {
            // a page on top (channel, settings, a list…) brings its own top bar, like YouTube
            val pageOpen = searchOpen || channelOpen != null || playlistOpen != null || downloadsOpen ||
                settingsOpen || libraryOpen != null || exploreOpen != null
            if (!pageOpen && TOP_TABS.any { it.first == tab }) TopHeader(tab)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // tabs cross-fade instead of jumping
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(140)) },
                    label = "tabs"
                ) { t ->
                    when (t) {
                        Tab.HOME -> HomeScreen()
                        Tab.SHORTS -> ShortsScreen()
                        Tab.SUBS -> SubscriptionsScreen()
                        Tab.MUSIC -> MusicScreen()
                        Tab.LIVE -> LiveScreen()
                        Tab.PODCASTS -> PodcastsScreen()
                        Tab.MORE -> MoreScreen()
                        Tab.YOU -> YouScreen()
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = searchOpen,
                    enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { -it / 12 },
                    exit = fadeOut(tween(140))
                ) { SearchScreen() }
                // channel page slides in from the side
                androidx.compose.animation.AnimatedVisibility(
                    visible = channelOpen != null,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) {
                    var last by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(channelOpen) }
                    if (channelOpen != null) last = channelOpen
                    last?.let { androidx.compose.runtime.key(it.url) { ChannelScreen(it) } }
                }
                // playlist page (opened from «أنت» or a channel) on top of the channel page
                androidx.compose.animation.AnimatedVisibility(
                    visible = playlistOpen != null,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) {
                    var lastP by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playlistOpen) }
                    if (playlistOpen != null) lastP = playlistOpen
                    lastP?.let { androidx.compose.runtime.key(it.localId ?: it.remote?.url) { PlaylistScreen(it) } }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = downloadsOpen,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) { DownloadsScreen() }
                // «استكشف» lists, your library lists and the settings page slide in the same way
                androidx.compose.animation.AnimatedVisibility(
                    visible = exploreOpen != null,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) {
                    var lastE by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(exploreOpen) }
                    if (exploreOpen != null) lastE = exploreOpen
                    lastE?.let { (title, id) -> androidx.compose.runtime.key(id) { ExploreScreen(title, id) } }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = libraryOpen != null,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) {
                    var lastL by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(libraryOpen) }
                    if (libraryOpen != null) lastL = libraryOpen
                    lastL?.let { androidx.compose.runtime.key(it) { LibraryListScreen(it) } }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = settingsOpen,
                    enter = fadeIn(tween(180)) + androidx.compose.animation.slideInHorizontally(tween(260)) { -it / 4 },
                    exit = fadeOut(tween(160)) + androidx.compose.animation.slideOutHorizontally(tween(200)) { -it / 4 }
                ) { SettingsScreen() }
            }
            if (!(watchOpen && isLandscape)) BottomBar(tab)
        }

        // floating mini player (drag it, fling it away, tap to reopen)
        if (nowPlaying != null && !watchOpen && tab != Tab.SHORTS) {
            androidx.compose.runtime.key(nowPlaying?.url) { FloatingMiniPlayer() }
        }

        AnimatedVisibility(
            visible = watchOpen && nowPlaying != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(240, easing = FastOutLinearInEasing)) { it } + fadeOut(tween(200, delayMillis = 60))
        ) {
            WatchScreen(isLandscape)
        }

        if (sheetFor != null) ItemSheet()
        AddToPlaylistPanel()
        DownloadPanel()
        DownloadListPanel()
        if (AppState.newPlaylist.value) {
            NameInputPanel("قايمة جديدة", "", "إنشاء", onClose = { AppState.newPlaylist.value = false }) { name ->
                val p = com.ali.mushahad.next.data.Store.createPlaylist(name)
                AppState.newPlaylist.value = false
                openPlaylist(PlaylistRef(localId = p.id))
            }
        }
        PlayerSettingsPanel()
    }
}

/** YouTube's top bar: logo, then bell and search; under it the text tabs. */
@Composable
private fun TopHeader(current: Tab) {
    Column(Modifier.fillMaxWidth().background(G.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo()
            Spacer(Modifier.weight(1f))
            IconBtn(Ic.BELL, "الإشعارات", G.text, 48.dp, 25.dp) { goTab(Tab.SUBS) }
            IconBtn(Ic.SEARCH, "بحث", G.text, 48.dp, 25.dp) { AppState.searchOpen.value = true }
        }
        LiquidTabs(TOP_TABS, current)
    }
}

/** Tab pills with a bubble you can grab and drag; it stretches like a drop of water and settles on the nearest tab. */
@Composable
private fun LiquidTabs(tabs: List<Pair<Tab, String>>, current: Tab) {
    val bounds = remember { androidx.compose.runtime.mutableStateMapOf<Tab, androidx.compose.ui.geometry.Rect>() }
    var rowOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val left = remember { androidx.compose.animation.core.Animatable(0f) }
    val right = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val fast = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
    val slow = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.62f, stiffness = 260f)
    val follow = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.85f, stiffness = 420f)
    val target = bounds[current]

    suspend fun glideTo(r: androidx.compose.ui.geometry.Rect) {
        val goingRight = r.left > left.value
        kotlinx.coroutines.coroutineScope {
            launch { left.animateTo(r.left, if (goingRight) slow else fast) }
            launch { right.animateTo(r.right, if (goingRight) fast else slow) }
        }
    }
    /** Bubble width at a given center: blends the widths of the two tabs it is between. */
    fun widthAt(cx: Float): Float {
        val rs = bounds.values.sortedBy { it.center.x }
        if (rs.isEmpty()) return right.value - left.value
        if (cx <= rs.first().center.x) return rs.first().width
        if (cx >= rs.last().center.x) return rs.last().width
        val i = rs.indexOfLast { it.center.x <= cx }
        val a = rs[i]; val b = rs[i + 1]
        val t = (cx - a.center.x) / (b.center.x - a.center.x)
        return a.width + (b.width - a.width) * t
    }
    fun nearest(x: Float): Tab? = bounds.minByOrNull { (_, r) -> kotlin.math.abs(r.center.x - x) }?.key

    LaunchedEffect(target) {
        val r = target ?: return@LaunchedEffect
        if (!placed) { left.snapTo(r.left); right.snapTo(r.right); placed = true; return@LaunchedEffect }
        if (!dragging) glideTo(r)
    }
    val hovered = if (dragging) nearest((left.value + right.value) / 2f) else current

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp).padding(top = 2.dp, bottom = 8.dp)
            .onGloballyPositioned { rowOrigin = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val x0 = down.position.x + rowOrigin.x
                    val y0 = down.position.y + rowOrigin.y
                    val cur = bounds[AppState.tab.value] ?: return@awaitEachGesture
                    // only a touch on the bubble itself grabs it
                    if (!placed || x0 < left.value - 8f || x0 > right.value + 8f || y0 < cur.top - 8f || y0 > cur.bottom + 8f) return@awaitEachGesture
                    val width0 = right.value - left.value
                    val grab = (x0 - left.value) / width0.coerceAtLeast(1f)   // where on the bubble the finger is (0..1)
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    var moved = false
                    horizontalDrag(down.id) { ch ->
                        ch.consume()
                        moved = true
                        dragging = true
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        val fx = ch.position.x + rowOrigin.x
                        val first = bounds.values.minOf { it.left }
                        val last = bounds.values.maxOf { it.right }
                        val c0 = (fx - grab * width0 + width0 / 2f).coerceIn(first - 20f, last + 20f)
                        val width = widthAt(c0)
                        val l = c0 - width / 2f
                        val r = c0 + width / 2f
                        val goingRight = l > left.value
                        scope.launch { if (goingRight) right.snapTo(r) else left.snapTo(l) }
                        scope.launch { if (goingRight) left.animateTo(l, follow) else right.animateTo(r, follow) }
                    }
                    if (moved) {
                        val v = tracker.calculateVelocity().x
                        val center = (left.value + right.value) / 2f
                        val t = nearest(center + v * 0.12f) ?: AppState.tab.value
                        val r = bounds[t]
                        dragging = false
                        if (r != null) scope.launch { glideTo(r) }
                        if (t != AppState.tab.value) goTab(t)
                    }
                }
            }
            .drawBehind {
                val ref = target ?: return@drawBehind
                if (!placed) return@drawBehind
                val l = left.value - rowOrigin.x
                val w = right.value - left.value
                val h = ref.height
                // a little squash while it travels or stretches
                val stretch = (kotlin.math.abs(w - ref.width) / ref.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val hh = h * (1f - 0.14f * stretch)
                val top = ref.top - rowOrigin.y + (h - hh) / 2f
                val rad = androidx.compose.ui.geometry.CornerRadius(hh / 2f)
                drawRoundRect(G.tabOn, androidx.compose.ui.geometry.Offset(l, top), androidx.compose.ui.geometry.Size(w, hh), rad)
                drawRoundRect(G.tabOnLine, androidx.compose.ui.geometry.Offset(l, top), androidx.compose.ui.geometry.Size(w, hh), rad,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (t, label) ->
            val on = t == hovered
            Text(
                label,
                style = G.t(16, FontWeight.Medium, if (on) G.text else Color(0xFFE6E6E6), 1.2f),
                modifier = Modifier
                    .onGloballyPositioned { c ->
                        val p = c.positionInRoot()
                        bounds[t] = androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
                    }
                    .clip(RoundedCornerShape(19.dp))
                    .clickable { goTab(t) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

/** Our own mark in the place where YouTube puts its logo. */
@Composable
fun Logo() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(30.dp).height(21.dp).clip(RoundedCornerShape(6.dp)).background(G.red), contentAlignment = Alignment.Center) {
            Icon(Ic.of(Ic.PLAY, filled = true), null, tint = Color.White, modifier = Modifier.size(12.dp))
        }
        Spacer(Modifier.width(5.dp))
        Text("مُشاهَد", style = G.t(20, FontWeight.Bold, G.text, 1.1f))
    }
}

private fun goTab(t: Tab) {
    if (t == Tab.SHORTS) AppState.shortsList.value = emptyList()
    AppState.tab.value = t
    AppState.searchOpen.value = false
    AppState.watchOpen.value = false
    AppState.channelOpen.value = null
    AppState.playlistOpen.value = null
    AppState.downloadsOpen.value = false
    AppState.settingsOpen.value = false
    AppState.libraryOpen.value = null
    AppState.exploreOpen.value = null
}

/** Icons only, filled when selected — like YouTube. */
@Composable
private fun BottomBar(current: Tab) {
    val items = listOf(
        Triple(Tab.HOME, "الرئيسية", Ic.HOME),
        Triple(Tab.SHORTS, "Shorts", Ic.SHORTS),
        Triple(Tab.YOU, "أنت", Ic.YOU)
    )
    val dark = current == Tab.SHORTS
    Column(Modifier.fillMaxWidth().background(if (dark) Color.Black else G.bg)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(G.line))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(52.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (t, label, path) ->
                val active = t == current || (t == Tab.HOME && TOP_TABS.any { it.first == current })
                Box(
                    Modifier.weight(1f).height(52.dp).clickable(onClickLabel = label) { goTab(t) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Ic.of(path, filled = active), label, tint = Color.White, modifier = Modifier.size(27.dp))
                }
            }
        }
    }
}

/** Blocks touches from reaching what is underneath. */
fun Modifier.swallowTouches(): Modifier = this.clickable(
    interactionSource = MutableInteractionSource(), indication = null, onClick = {}
)
