package com.ali.mushahad.next.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.ali.mushahad.next.data.Channel
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import com.ali.mushahad.next.player.Players
import kotlinx.coroutines.delay

@Composable
fun ShortsScreen() {
    val context = LocalContext.current
    var list by remember { mutableStateOf(AppState.shortsList.value.ifEmpty { AppState.homeShorts.value }) }
    val start = if (AppState.shortsList.value.isNotEmpty()) AppState.shortsStart.value else 0
    var loading by remember { mutableStateOf(list.isEmpty()) }

    LaunchedEffect(Unit) {
        if (list.isEmpty()) {
            try {
                val home = Repo.home()
                AppState.homeEntries.value = home.entries
                AppState.homeShorts.value = home.shorts
                AppState.homeLoaded.value = true
                list = home.shorts
            } catch (_: Exception) { }
            loading = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (list.isEmpty()) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                if (loading) CircularProgressIndicator(color = G.accent)
                Spacer(Modifier.height(12.dp))
                Text(if (loading) "بنجهّز الـ Shorts…" else "مفيش Shorts دلوقتي", style = G.t(14, color = G.muted))
            }
            return@Box
        }
        val pager = rememberPagerState(initialPage = start.coerceIn(0, list.size - 1)) { list.size }
        val player = remember { Players.shorts(context) }
        var ready by remember { mutableStateOf(false) }
        var paused by remember { mutableStateOf(false) }
        var likeCount by remember { mutableLongStateOf(-1L) }

        LaunchedEffect(pager.settledPage, list) {
            val v = list[pager.settledPage]
            ready = false
            paused = false
            likeCount = -1
            player.stop()
            Players.pauseAllExcept(player)
            try {
                val info = Repo.streamInfo(v.url)
                likeCount = info.likeCount
                val src = Players.mediaSource(info, maxHeight = 1080) ?: return@LaunchedEffect
                player.setMediaSource(src)
                player.prepare()
                player.playWhenReady = true
            } catch (_: Exception) {
                delay(600)
                if (pager.settledPage + 1 < list.size) pager.animateScrollToPage(pager.settledPage + 1)
            }
        }
        DisposableEffect(player) {
            val l = object : Player.Listener {
                override fun onRenderedFirstFrame() { ready = true }
            }
            player.addListener(l)
            onDispose { player.removeListener(l); player.stop() }
        }

        VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { list[it].url }) { page ->
            val v = list[page]
            val current = page == pager.settledPage
            Box(Modifier.fillMaxSize()) {
                Img(v.thumb, Modifier.fillMaxSize())
                if (current) {
                    PlayerSurface(player, Modifier.fillMaxSize(), zoom = true)
                    if (!ready) CircularProgressIndicator(color = G.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (player.isPlaying) { player.pause(); paused = true } else { player.play(); paused = false }
                    }
                )
                if (current && paused) {
                    Icon(Ic.of(Ic.PLAY, filled = true), "تشغيل", tint = Color.White.copy(alpha = .85f), modifier = Modifier.align(Alignment.Center).size(64.dp))
                }
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(280.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC0000000)))))
                Text("Shorts", style = G.t(20, FontWeight.Bold, Color.White, 1.2f), modifier = Modifier.statusBarsPadding().padding(16.dp))

                Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 90.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val liked = Store.liked.contains(v.url)
                    ShortAction(Ic.LIKE, if (current && likeCount >= 0) fmtCount(likeCount) else "إعجاب", liked) { Store.toggleLike(v.url) }
                    ShortAction(Ic.COMMENT, "التعليقات") { player.pause(); paused = true; openVideo(v) }
                    ShortAction(Ic.SHARE, "مشاركة") {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v.url), "مشاركة"))
                    }
                    ShortAction(Ic.MUSIC_OFF, "بدون موسيقى", Store.noMusic.value) { Store.setNoMusic(context, !Store.noMusic.value) }
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 80.dp, bottom = 22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(v.avatar, v.channel, 32.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("@" + v.channel, style = G.t(14, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(8.dp))
                        val subbed = Store.isSubscribed(v.channelUrl)
                        Text(
                            if (subbed) "مشترك" else "اشترك",
                            style = G.t(12, FontWeight.Bold, if (subbed) Color.White else G.accentInk, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(15.dp)).background(if (subbed) Color(0x33FFFFFF) else G.accent)
                                .clickable { if (v.channelUrl.isNotBlank()) Store.toggleSubscription(Channel(v.channelUrl, v.channel, v.avatar)) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(v.title, style = G.t(14, color = Color.White, line = 1.5f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ShortAction(path: String, label: String, on: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(if (on) G.accentSoft else Color(0x26FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(Ic.of(path), label, tint = if (on) G.accent else Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, style = G.t(11, FontWeight.SemiBold, Color.White, 1.2f), maxLines = 1)
    }
}
