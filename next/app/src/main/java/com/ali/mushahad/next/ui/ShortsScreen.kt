package com.ali.mushahad.next.ui

import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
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
    var list by remember { mutableStateOf(AppState.shortsList.value.ifEmpty { Store.unseenFirst(AppState.homeShorts.value) }.uniq()) }
    val start = if (AppState.shortsList.value.isNotEmpty()) AppState.shortsStart.value else 0
    var loading by remember { mutableStateOf(list.isEmpty()) }
    var mode by remember { mutableStateOf("all") }          // "all" or "subs"
    var muted by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf("") }             // "", "menu", "desc", "cc", "q", "comments"
    var info by remember { mutableStateOf<org.schabi.newpipe.extractor.stream.StreamInfo?>(null) }
    var comments by remember { mutableStateOf<Repo.Comments?>(null) }
    var caption by remember { mutableStateOf<Players.Caption?>(null) }
    var quality by remember { mutableStateOf(0) }            // 0 = automatic (480p)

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

    val scope = androidx.compose.runtime.rememberCoroutineScope()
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
        var failed by remember { mutableStateOf(false) }     // this Short didn't load: say so, with «جرّب تاني»
        var attempt by remember { mutableStateOf(0) }
        val skipped = remember { intArrayOf(0) }              // broken Shorts skipped in a row
        val retried = remember { HashSet<String>() }          // links already renewed once
        var likeCount by remember { mutableLongStateOf(-1L) }

        suspend fun prepare(p: androidx.media3.exoplayer.ExoPlayer, v: Vid): Boolean {
            if (loadedUrl[p] == v.url) return true
            val info = Repo.streamInfo(v.url)
            val base = Players.mediaSource(info, maxHeight = if (quality == 0) 480 else quality, allowHls = quality == 0, audioTrack = com.ali.mushahad.next.player.AudioPick.defaultTrack(info)) ?: return false
            val src = Players.withCaptionFor(base, caption?.takeIf { loadedUrl.isEmpty() || true }?.let { c -> if (Players.captionsOf(info).any { it.url == c.url }) c else null })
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

        LaunchedEffect(pager.settledPage, list, attempt) {
            val page = pager.settledPage
            val v = list[page]
            paused = false
            failed = false
            likeCount = -1
            info = null; comments = null; caption = null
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
                // a page opened over the Shorts meanwhile: stay quiet
                chosen.playWhenReady = !AppState.pageOpen() && !AppState.watchOpen.value
                skipped[0] = 0
                launch(kotlinx.coroutines.Dispatchers.IO) { Store.shortSeen(v.url) }
                val inf = Repo.streamInfo(v.url)
                info = inf
                likeCount = inf.likeCount
                launch { try { comments = Repo.comments(v.url) } catch (_: Exception) { } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // one broken Short is skipped; with no internet (or many in a row) stop and say so
                if (Players.isOnline(context) && skipped[0] < 3 && page + 1 < list.size) {
                    skipped[0]++
                    delay(600)
                    pager.animateScrollToPage(page + 1)
                } else failed = true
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
        /** A Short stopped with an error: get new links once, then give up and say so. */
        fun broke(p: androidx.media3.exoplayer.ExoPlayer) {
            val url = loadedUrl.remove(p) ?: return
            if (p !== active) return // the next one, still waiting: it's prepared again when you reach it
            Repo.forget(url)
            if (Players.isOnline(context) && retried.add(url)) attempt++ else failed = true
        }
        DisposableEffect(playerA, playerB) {
            val la = object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) = broke(playerA)
                override fun onRenderedFirstFrame() { if (active === playerA) ready = true }
                override fun onPlaybackStateChanged(state: Int) { if (active === playerA && state == Player.STATE_READY) ready = true }
            }
            val lb = object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) = broke(playerB)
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
        // quiet while a page or a video covers the Shorts; carries on when you're back (also from another app)
        val covered = AppState.pageOpen() || AppState.watchOpen.value
        LaunchedEffect(covered, AppState.resumeTick.value) {
            if (covered) { playerA.pause(); playerB.pause() }
            else if (!paused && !failed && loadedUrl[active] != null) { Players.pauseAllExcept(active); active.play() }
        }
        LaunchedEffect(muted, active) { playerA.volume = if (muted) 0f else 1f; playerB.volume = if (muted) 0f else 1f }
        // switching between «all» and «subscriptions»
        LaunchedEffect(mode) {
            if (mode == "subs") {
                loading = true
                val l = try { Repo.subsShorts() } catch (_: Exception) { emptyList() }
                if (l.isNotEmpty()) { list = l; pager.scrollToPage(0) } else { mode = "all" }
                loading = false
            } else if (list !== AppState.homeShorts.value && AppState.homeShorts.value.isNotEmpty() && AppState.shortsList.value.isEmpty()) {
                list = AppState.homeShorts.value.uniq(); pager.scrollToPage(0)
            }
        }
        /** Re-loads the current Short with new quality / captions, keeping its place. */
        fun reloadCurrent() {
            val v = list.getOrNull(pager.settledPage) ?: return
            val pos = player.currentPosition
            loadedUrl.remove(player)
            scope.launch {
                try { if (prepare(player, v)) { player.seekTo(pos); player.playWhenReady = true } } catch (_: Exception) { }
            }
        }

        VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { list[it].url }) { page ->
            val v = list[page]
            val current = page == pager.settledPage
            Box(Modifier.fillMaxSize()) {
                Img(v.thumb, Modifier.fillMaxSize(), tall = true)
                if (current) {
                    PlayerSurface(player, Modifier.fillMaxSize(), zoom = true, texture = true)
                    if (!ready && !failed) CircularProgressIndicator(color = G.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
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
                if (current && failed) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (Players.isOnline(context)) "الـ Short ده مش راضي يشتغل" else "مفيش نت", style = G.t(16, FontWeight.Medium, Color.White, 1.3f))
                        Spacer(Modifier.height(12.dp))
                        Text("جرّب تاني", style = G.t(14, FontWeight.Medium, Color.Black, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White)
                                .clickable { retried.remove(v.url); attempt++ }.padding(horizontal = 20.dp, vertical = 9.dp))
                    }
                }
                if (!clean) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(300.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB0000000)))))
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(170.dp).background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))))

                // side buttons
                Column(
                    Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomLeft).padding(start = 6.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val liked = Store.liked.contains(v.url)
                    ShortAction(Ic.HEART, if (current && likeCount >= 0) fmtCount(likeCount) else "إعجاب", liked, tintOn = G.red) {
                        if (!liked) com.ali.mushahad.next.data.Taste.liked(v); Store.toggleLike(v.url, v)
                    }
                    val cc = if (current) comments?.count ?: -1 else -1
                    ShortAction(Ic.COMMENT, if (cc > 0) fmtCount(cc.toLong()) else "التعليقات") { sheet = "comments" }
                    val saved = Store.isSaved(v.url)
                    ShortAction(Ic.SAVE, if (saved) "محفوظ" else "حفظ", saved) { Store.toggleSaved(v) }
                    ShortAction(Ic.SHARE, "مشاركة") {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v.url), "مشاركة"))
                    }
                    ShortAction(Ic.MUSIC_OFF, "إخفاء\nالمزيكا", Store.noMusic.value) { toggleHideMusic(context) }
                    Box(
                        Modifier.padding(top = 4.dp).size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(2.dp)
                            .clip(RoundedCornerShape(8.dp)).clickable { openChannel(Channel(v.channelUrl, v.channel, v.avatar)) }
                    ) { Img(v.avatar, Modifier.fillMaxSize()) }
                }
                // channel, subscribe, description
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 80.dp, bottom = 26.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val openCh = { openChannel(Channel(v.channelUrl, v.channel, v.avatar)) }
                        Avatar(v.avatar, v.channel, 36.dp, Modifier.clip(CircleShape).clickable { openCh() })
                        Spacer(Modifier.width(10.dp))
                        Text("@" + v.channel.replace(" ", ""), style = G.t(16, FontWeight.Medium, Color.White, 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).clickable { openCh() })
                        Spacer(Modifier.width(10.dp))
                        val subbed = Store.isSubscribed(v.channelUrl)
                        Text(
                            if (subbed) "مشترك" else "الاشتراك",
                            style = G.t(14, FontWeight.Medium, if (subbed) Color.White else Color.Black, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (subbed) Color(0x55FFFFFF) else Color.White)
                                .clickable { if (v.channelUrl.isNotBlank()) Store.toggleSubscription(Channel(v.channelUrl, v.channel, v.avatar)) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(v.title, style = G.t(15, color = Color.White, line = 1.4f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { sheet = "desc" })
                }
                }
                if (current) ShortProgress(player, Modifier.align(Alignment.BottomCenter))
            }
        }

        // top bar: back · Shorts … sound · search · ⋯
        if (!clean) Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ic.BACK, "رجوع", Color.White, 48.dp, 26.dp) { AppState.leaveShorts() }
                Text("Shorts", style = G.t(22, FontWeight.Bold, Color.White, 1.2f), modifier = Modifier.padding(start = 4.dp))
                Spacer(Modifier.weight(1f))
                IconBtn(if (muted) Ic.MUTED else Ic.SOUND, if (muted) "تشغيل الصوت" else "كتم الصوت", Color.White, 48.dp, 26.dp) { muted = !muted }
                IconBtn(Ic.SEARCH, "بحث", Color.White, 48.dp, 26.dp) { AppState.openSearch() }
                IconBtn(Ic.MORE_H, "خيارات", Color.White, 48.dp, 26.dp, filled = true) { sheet = "menu" }
            }
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    ShortChip(Ic.SUBS, "الاشتراكات", mode == "subs") {
                        if (Store.subscriptions.isEmpty()) android.widget.Toast.makeText(context, "اشترك في قنوات الأول", android.widget.Toast.LENGTH_SHORT).show()
                        else mode = if (mode == "subs") "all" else "subs"
                    }
                }
                item { ShortChip(Ic.HOME, "الفيديوهات", false) { AppState.goTab(Tab.HOME) } }
            }
        }
        if (clean) {
            // clean screen: a tap anywhere near the top brings the buttons back
            Text("اضغط هنا لإظهار الأزرار", style = G.t(13, color = Color(0xAAFFFFFF)),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(10.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color(0x55000000)).clickable { clean = false }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        if (loading) CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(40.dp))

        // bottom sheets
        val v = list.getOrNull(pager.settledPage)
        if (sheet.isNotEmpty() && v != null) {
            androidx.activity.compose.BackHandler { sheet = if (sheet == "cc" || sheet == "q") "menu" else "" }
            if (sheet == "comments") {
                Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable { sheet = "" })
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.7f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))) {
                    CommentsPanel(v.url, comments) { sheet = "" }
                }
            } else ShortSheet(onDismiss = { sheet = "" }) {
                when (sheet) {
                    "menu" -> {
                        SheetItem(Ic.MENU, "الوصف") { sheet = "desc" }
                        SheetItem(Ic.FS, "الشاشة النظيفة") { clean = true; sheet = "" }
                        SheetItem(Ic.CC, "الترجمة", caption?.label ?: "متوقفة") { sheet = "cc" }
                        SheetItem(Ic.SETTINGS, "الجودة", if (quality == 0) "الجودة التلقائية (480p)" else "${quality}p") { sheet = "q" }
                        SheetItem(Ic.CLOSE, "لا يهمّني") {
                            com.ali.mushahad.next.data.Taste.notInterested(v); sheet = ""
                            android.widget.Toast.makeText(context, "تمام، هنقلّل الفيديوهات اللي زي ده", android.widget.Toast.LENGTH_SHORT).show()
                            scope.launch { if (pager.settledPage + 1 < list.size) pager.animateScrollToPage(pager.settledPage + 1) }
                        }
                        SheetItem(Ic.CLOSE, "عدم اقتراح هذه القناة") {
                            com.ali.mushahad.next.data.Taste.blockChannel(v.channelUrl); sheet = ""
                            list = list.filter { Store.channelKey(it.channelUrl) != Store.channelKey(v.channelUrl) || it.url == v.url }
                            android.widget.Toast.makeText(context, "مش هنقترح «${v.channel}» تاني", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    "desc" -> {
                        Text(v.title, style = G.t(17, FontWeight.Bold, line = 1.4f), modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                        val i = info
                        Text(
                            listOfNotNull(
                                i?.likeCount?.takeIf { it >= 0 }?.let { fmtCount(it) + " إعجاب" },
                                fmtViews(i?.viewCount ?: v.views), fmtWhen(v.published, i?.textualUploadDate ?: v.whenText)
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            style = G.t(13, color = G.muted), modifier = Modifier.padding(horizontal = 20.dp)
                        )
                        Text(
                            i?.description?.content?.replace(Regex("<br\\s*/?>"), "\n")?.replace(Regex("<[^>]+>"), "")?.trim()?.ifBlank { null } ?: "مفيش وصف",
                            style = G.t(14, color = G.text, line = 1.5f),
                            modifier = Modifier.padding(20.dp).clip(RoundedCornerShape(12.dp)).background(G.surface2).padding(12.dp)
                        )
                    }
                    "cc" -> {
                        SheetItem(null, "متوقفة", selected = caption == null) { caption = null; sheet = ""; reloadCurrent() }
                        val caps = info?.let { Players.captionsOf(it) } ?: emptyList()
                        caps.forEach { c -> SheetItem(null, c.label + if (c.auto && !c.translated) " (تلقائية)" else "", selected = caption == c) { caption = c; sheet = ""; reloadCurrent() } }
                        if (caps.isEmpty()) Text("الفيديو ده مفيهوش ترجمة", style = G.t(14, color = G.muted), modifier = Modifier.padding(20.dp))
                    }
                    "q" -> {
                        listOf(0 to "تلقائية (480p)", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p", 240 to "240p (توفير)").forEach { (q, l) ->
                            SheetItem(null, l, selected = quality == q) { quality = q; sheet = ""; reloadCurrent() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortChip(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(24.dp)).background(if (on) Color.White else Color(0x55303030)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ic.of(icon), null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = G.t(16, FontWeight.Medium, if (on) Color.Black else Color.White, 1.2f))
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ShortSheet(onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() })
    Column(
        Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF212121))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .androidx_navPad().padding(top = 8.dp, bottom = 10.dp)
            .heightIn(max = 560.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF666666)))
        Spacer(Modifier.height(8.dp))
        content()
    }
}

private fun Modifier.androidx_navPad(): Modifier = this.then(Modifier.navigationBarsPadding())

@Composable
private fun SheetItem(icon: String?, label: String, value: String = "", selected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(Ic.of(icon), null, tint = Color.White, modifier = Modifier.size(26.dp)); Spacer(Modifier.width(20.dp)) }
        else { Text(if (selected) "✓" else "", style = G.t(18, FontWeight.Bold, Color.White, 1.2f), modifier = Modifier.width(30.dp)) }
        Text(label, style = G.t(17, color = Color.White, line = 1.2f), modifier = Modifier.weight(1f))
        if (value.isNotBlank()) Text("$value  ›", style = G.t(14, color = G.muted, line = 1.2f))
    }
}

/** The thin progress line at the bottom of a Short; drag it to move. */
@Composable
private fun ShortProgress(player: androidx.media3.exoplayer.ExoPlayer, modifier: Modifier) {
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) { while (true) { pos = player.currentPosition; dur = player.duration.coerceAtLeast(0); delay(100) } }
    val frac = drag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Box(
            modifier.fillMaxWidth().height(24.dp)
                .pointerInput(dur) {
                    awaitEachGesture {
                        val down = awaitFirstDown(); if (dur <= 0) return@awaitEachGesture
                        down.consume(); drag = (down.position.x / size.width).coerceIn(0f, 1f)
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) { ch.consume(); break }
                            ch.consume(); drag = (ch.position.x / size.width).coerceIn(0f, 1f)
                        }
                        drag?.let { player.seekTo((it * dur).toLong()) }; drag = null
                    }
                }
                .drawBehind {
                    val h = (if (drag != null) 4.dp else 2.dp).toPx()
                    val y = size.height - h - 1.dp.toPx()
                    drawRect(Color(0x55FFFFFF), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h))
                    drawRect(G.red, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width * frac, h))
                    drawCircle(G.red, (if (drag != null) 8.dp else 5.dp).toPx(), androidx.compose.ui.geometry.Offset(size.width * frac, y + h / 2))
                }
        )
    }
}

@Composable
private fun ShortAction(path: String, label: String, on: Boolean = false, tintOn: Color = Color.White, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(68.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 2.dp)
    ) {
        Icon(Ic.of(path, filled = on), label, tint = if (on) tintOn else Color.White, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = G.t(13, FontWeight.Medium, Color.White, 1.2f)
                .copy(shadow = Shadow(Color.Black, Offset(0f, 1.5f), 6f), textAlign = TextAlign.Center),
            maxLines = 2
        )
    }
}
