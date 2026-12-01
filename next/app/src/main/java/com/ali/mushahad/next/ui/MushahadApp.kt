package com.ali.mushahad.next.ui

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
    BackHandler(enabled = playerMenu || addTo != null || dlFor != null || dlList != null || sheetFor != null || watchOpen || downloadsOpen || playlistOpen != null || channelOpen != null || searchOpen || tab != Tab.HOME) {
        when {
            playerMenu -> AppState.playerMenu.value = false
            addTo != null -> AppState.addToPlaylist.value = null
            dlFor != null -> AppState.downloadFor.value = null
            dlList != null -> AppState.downloadList.value = null
            sheetFor != null -> AppState.sheetFor.value = null
            watchOpen -> AppState.watchOpen.value = false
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

@Composable
private fun BottomBar(current: Tab) {
    val items = listOf(
        Triple(Tab.HOME, "الرئيسية", Ic.HOME),
        Triple(Tab.SHORTS, "Shorts", Ic.SHORTS),
        Triple(Tab.SUBS, "الاشتراكات", Ic.SUBS),
        Triple(Tab.YOU, "أنت", Ic.YOU)
    )
    val dark = current == Tab.SHORTS
    Column(Modifier.fillMaxWidth().background(if (dark) Color.Black else G.bar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(G.line))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(62.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (t, label, path) ->
                val active = t == current
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = label) {
                        if (t == Tab.SHORTS) AppState.shortsList.value = emptyList()
                        AppState.tab.value = t
                        AppState.searchOpen.value = false
                        AppState.watchOpen.value = false
                        AppState.channelOpen.value = null
                        AppState.playlistOpen.value = null
                        AppState.downloadsOpen.value = false
                    }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val pillW by animateDpAsState(if (active) 58.dp else 34.dp, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "pill")
                    val pillC by animateColorAsState(if (active) G.accentSoft else Color.Transparent, tween(200), label = "pillC")
                    val iconC by animateColorAsState(if (active) G.accent else G.muted, tween(200), label = "iconC")
                    Box(
                        Modifier.width(pillW).height(30.dp).clip(RoundedCornerShape(15.dp)).background(pillC),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Ic.of(path), label, tint = iconC, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(label, style = G.t(11, if (active) FontWeight.Bold else FontWeight.Normal, if (active) G.accent else G.muted, 1.2f))
                }
            }
        }
    }
}

/** Blocks touches from reaching what is underneath. */
fun Modifier.swallowTouches(): Modifier = this.clickable(
    interactionSource = MutableInteractionSource(), indication = null, onClick = {}
)
