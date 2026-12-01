package com.ali.mushahad.next.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
    BackHandler(enabled = playerMenu || sheetFor != null || watchOpen || searchOpen || tab != Tab.HOME) {
        when {
            playerMenu -> AppState.playerMenu.value = false
            sheetFor != null -> AppState.sheetFor.value = null
            watchOpen -> AppState.watchOpen.value = false
            searchOpen -> AppState.searchOpen.value = false
            else -> AppState.tab.value = Tab.HOME
        }
    }

    Box(Modifier.fillMaxSize().background(G.bg)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.HOME -> HomeScreen()
                    Tab.SHORTS -> ShortsScreen()
                    Tab.SUBS -> SubscriptionsScreen()
                    Tab.YOU -> YouScreen()
                }
                if (searchOpen) SearchScreen()
            }
            if (nowPlaying != null && !watchOpen && tab != Tab.SHORTS) MiniPlayer()
            if (!(watchOpen && isLandscape)) BottomBar(tab)
        }

        AnimatedVisibility(
            visible = watchOpen && nowPlaying != null,
            enter = slideInVertically(tween(260)) { it / 3 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { it / 3 } + fadeOut(tween(180))
        ) {
            WatchScreen(isLandscape)
        }

        if (sheetFor != null) ItemSheet()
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
                    }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.width(58.dp).height(30.dp).clip(RoundedCornerShape(15.dp))
                            .background(if (active) G.accentSoft else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Ic.of(path), label, tint = if (active) G.accent else G.muted, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(label, style = G.t(11, if (active) FontWeight.Bold else FontWeight.Normal, if (active) G.accent else G.muted, 1.2f))
                }
            }
        }
    }
}

@Composable
private fun MiniPlayer() {
    val vid = Players.nowPlaying.value ?: return
    val context = LocalContext.current
    val player = remember { Players.main(context) }
    val playing = rememberIsPlaying(player)
    Column(Modifier.fillMaxWidth().background(Color(0xF0161D1A))) {
        Row(
            Modifier.fillMaxWidth().height(60.dp)
                .clickable { AppState.watchOpen.value = true }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(8.dp))) {
                PlayerSurface(player, Modifier.fillMaxSize(), zoom = false)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(vid.title, style = G.t(13, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(vid.channel, style = G.t(11, color = G.muted), maxLines = 1)
            }
            IconBtn(if (playing) Ic.PAUSE else Ic.PLAY, if (playing) "إيقاف مؤقت" else "تشغيل", filled = true, iconSize = 20.dp) {
                if (player.isPlaying) player.pause() else player.play()
            }
            IconBtn(Ic.CLOSE, "إغلاق") { Players.stopMain() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(G.line))
    }
}

/** Blocks touches from reaching what is underneath. */
fun Modifier.swallowTouches(): Modifier = this.clickable(
    interactionSource = MutableInteractionSource(), indication = null, onClick = {}
)
