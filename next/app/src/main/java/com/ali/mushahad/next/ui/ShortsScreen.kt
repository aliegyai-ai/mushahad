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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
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
    var list by remember { mutableStateOf(AppState.shortsList.value.ifEmpty { AppState.homeShorts.value }.uniq()) }
    val start = if (AppState.shortsList.value.isNotEmpty()) AppState.shortsStart.value else 0
    var loading by remember { mutableStateOf(list.isEmpty()) }

    LaunchedEffect(Unit) {
        if (list.isEmpty()) {
            try {
                val home = Repo.home()
                AppState.homeEntries.value = home.entries
                AppState.homeShorts.value = home.shorts
                AppState.homeLoaded.value = true
                list = home.shorts.uniq()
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
        // two players take turns: one plays the current Short, the other is already
        // loading the next one, so a swipe starts it with no waiting
        val playerA = remember { Players.shorts(context) }
        val playerB = remember { Players.shorts2(context) }
        val loadedUrl = remember { HashMap<androidx.media3.exoplayer.ExoPlayer, String>() }
        var active by remember { mutableStateOf(playerA) }
        val standby = if (active === playerA) playerB else playerA
        var standbyPage by remember { mutableStateOf(-1) }
        var ready by remember { mutableStateOf(false) }
        var paused by remember { mutableStateOf(false) }
        var likeCount by remember { mutableLongStateOf(-1L) }

        suspend fun prepare(p: androidx.media3.exoplayer.ExoPlayer, v: Vid): Boolean {
            if (loadedUrl[p] == v.url) return true
            val info = Repo.streamInfo(v.url)
            val src = Players.mediaSource(info, maxHeight = 720, audioTrack = com.ali.mushahad.next.player.AudioPick.defaultTrack(info)) ?: return false
            p.playWhenReady = false
            p.setMediaSource(src)
            p.prepare()
            loadedUrl[p] = v.url
            return true
        }

        // start getting the target Short ready as soon as a swipe passes half way
        LaunchedEffect(pager.currentPage, list) {
            val target = pager.currentPage
            if (target != pager.settledPage && loadedUrl.values.none { it == list[target].url }) {
                try {
                    val other = if (active === playerA) playerB else playerA
                    prepare(other, list[target])
                    standbyPage = target
                } catch (_: Exception) { }
            }
        }

        LaunchedEffect(pager.settledPage, list) {
            val page = pager.settledPage
            val v = list[page]
            paused = false
            likeCount = -1
            // use whichever player already has this Short; otherwise the free one
            val chosen = when (v.url) {
                loadedUrl[playerA] -> playerA
                loadedUrl[playerB] -> playerB
                else -> if (active === playerA) playerB else playerA
            }
            val other = if (chosen === playerA) playerB else playerA
            other.pause()
            Players.pauseAllExcept(chosen)
            active = chosen
            ready = chosen.playbackState == Player.STATE_READY && loadedUrl[chosen] == v.url
            try {
                if (!prepare(chosen, v)) throw IllegalStateException("no stream")
                chosen.seekTo(0)
                chosen.playWhenReady = true
                likeCount = Repo.streamInfo(v.url).likeCount
            } catch (_: Exception) {
                delay(600)
                if (page + 1 < list.size) pager.animateScrollToPage(page + 1)
                return@LaunchedEffect
            }
            // get the next one ready in the other player, and fetch the details of the 3 after it
            if (page + 1 < list.size) {
                try { if (prepare(other, list[page + 1])) standbyPage = page + 1 } catch (_: Exception) { }
            }
            for (k in page + 2..minOf(page + 3, list.size - 1)) {
                try { Repo.streamInfo(list[k].url) } catch (_: Exception) { }
            }
        }
        DisposableEffect(playerA, playerB) {
            val la = object : Player.Listener {
                override fun onRenderedFirstFrame() { if (active === playerA) ready = true }
                override fun onPlaybackStateChanged(state: Int) { if (active === playerA && state == Player.STATE_READY) ready = true }
            }
            val lb = object : Player.Listener {
                override fun onRenderedFirstFrame() { if (active === playerB) ready = true }
                override fun onPlaybackStateChanged(state: Int) { if (active === playerB && state == Player.STATE_READY) ready = true }
            }
            playerA.addListener(la)
            playerB.addListener(lb)
            onDispose {
                playerA.removeListener(la); playerB.removeListener(lb)
                playerA.stop(); playerB.stop()
                loadedUrl.clear()
            }
        }
        val player = active

        VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { list[it].url }) { page ->
            val v = list[page]
            val current = page == pager.settledPage
            Box(Modifier.fillMaxSize()) {
                Img(v.thumb, Modifier.fillMaxSize(), tall = true)
                if (current) {
                    PlayerSurface(player, Modifier.fillMaxSize(), zoom = true, texture = true)
                    if (!ready) CircularProgressIndicator(color = G.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
                } else if (page == standbyPage && loadedUrl[standby] == v.url) {
                    // the next Short is already on screen (paused on its first frame) while you swipe
                    PlayerSurface(standby, Modifier.fillMaxSize(), zoom = true, texture = true)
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
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val liked = Store.liked.contains(v.url)
                    ShortAction(Ic.LIKE, if (current && likeCount >= 0) fmtCount(likeCount) else "إعجاب", liked) { Store.toggleLike(v.url) }
                    ShortAction(Ic.COMMENT, "التعليقات") { player.pause(); paused = true; openVideo(v) }
                    ShortAction(Ic.SHARE, "مشاركة") {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v.url), "مشاركة"))
                    }
                    ShortAction(Ic.MUSIC_OFF, "بدون\nموسيقى", Store.noMusic.value) { Store.setNoMusic(context, !Store.noMusic.value) }
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 88.dp, bottom = 22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val openCh = { player.pause(); paused = true; openChannel(Channel(v.channelUrl, v.channel, v.avatar)) }
                        Avatar(v.avatar, v.channel, 32.dp, Modifier.clip(CircleShape).clickable { openCh() })
                        Spacer(Modifier.width(8.dp))
                        Text("@" + v.channel, style = G.t(14, FontWeight.SemiBold, Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clickable { openCh() })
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
    // dark round buttons + shadowed labels: readable on bright videos too
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 2.dp)
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (on) Color(0xCC0F2A1E) else Color(0x8C000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Ic.of(path), label, tint = if (on) G.accent else Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = G.t(11, FontWeight.SemiBold, Color.White, 1.2f)
                .copy(shadow = Shadow(Color.Black, Offset(0f, 1.5f), 6f), textAlign = TextAlign.Center),
            maxLines = 2
        )
    }
}
