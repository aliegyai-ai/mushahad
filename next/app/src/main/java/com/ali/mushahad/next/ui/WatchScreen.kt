package com.ali.mushahad.next.ui

import kotlinx.coroutines.launch
import android.content.Intent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.Channel
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import com.ali.mushahad.next.player.Players
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

@Composable
fun WatchScreen(landscape: Boolean) {
    val vid = Players.nowPlaying.value ?: return
    val context = LocalContext.current
    val player = remember { Players.main(context) }
    var info by remember(vid.url) { mutableStateOf<StreamInfo?>(null) }
    var error by remember(vid.url) { mutableStateOf<String?>(null) }
    var comments by remember(vid.url) { mutableStateOf<Repo.Comments?>(null) }
    var showAllComments by remember(vid.url) { mutableStateOf(false) }
    var showDescription by remember(vid.url) { mutableStateOf(false) }
    var showMenu by remember(vid.url) { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { releaseOrientation(context) }
    }
    // full screen: only the video, no clock or navigation bar; «رجوع» leaves full screen first
    androidx.compose.runtime.DisposableEffect(landscape) {
        if (landscape) hideSystemBars(context, true)
        onDispose { if (landscape) hideSystemBars(context, false) }
    }
    androidx.activity.compose.BackHandler(enabled = landscape && !AppState.playerMenu.value && AppState.sheetFor.value == null &&
        AppState.addToPlaylist.value == null && AppState.downloadFor.value == null &&
        // tablets and foldables don't turn when asked, so there «رجوع» closes the video as before
        context.resources.configuration.smallestScreenWidthDp < 600) { setFullScreen(context, false) }

    LaunchedEffect(vid.url) {
        // downloaded: start right away from the phone, details load if there's internet
        if (Players.loadedUrl != vid.url && Players.downloadFor(context, vid.url) != null) {
            if (Players.playOffline(context, vid)) Store.addHistory(vid)
        }
        try {
            val loaded = Repo.streamInfo(vid.url)
            info = loaded
            val full = Vid.from(loaded).copy(thumb = vid.thumb.ifBlank { Vid.best(loaded.thumbnails) })
            if (Players.loadedUrl != vid.url || player.playbackState == androidx.media3.common.Player.STATE_IDLE) {
                Players.playMain(context, full, loaded)
            }
            Store.addHistory(full)
        } catch (e: Exception) {
            // no internet but the video is downloaded: that's fine, no error box
            if (Players.loadedUrl != vid.url) error = Players.whyNot(context, e)
        }
        try { comments = Repo.comments(vid.url) } catch (_: Exception) { }
    }

    Box(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        if (landscape) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                PlayerSurface(player, Modifier.fillMaxSize())
                PlayerControls(player, landscape = true, onMinimize = { AppState.watchOpen.value = false }, modifier = Modifier.fillMaxSize())
                ResumedChip()
            }
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            // pinned player: always a 16:9 box at the top, the page scrolls under it
            Box(Modifier.statusBarsPadding().fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                PlayerSurface(player, Modifier.fillMaxSize())
                // until this video is in the player, its picture covers what was there before
                val waiting = Players.loadedUrl != vid.url
                if (waiting) Img(vid.thumb, Modifier.fillMaxSize())
                if (waiting && error == null && Players.mainError.value == null) {
                    CircularProgressIndicator(color = G.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
                PlayerControls(player, landscape = false, onMinimize = { AppState.watchOpen.value = false }, modifier = Modifier.fillMaxSize())
                ResumedChip()
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // the rounded card that sits right under the player
                item(key = "head") {
                    val i = info
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(G.surface, G.bg)))
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                    ) {
                        Text(vid.title, style = G.t(19, FontWeight.Bold, line = 1.4f), modifier = Modifier.clickable { showDescription = true })
                        Spacer(Modifier.height(6.dp))
                        // like YouTube: channel · likes · views · when · more
                        Text(
                            listOf(
                                i?.uploaderName ?: vid.channel,
                                fmtLikes(i?.likeCount ?: -1),
                                fmtViews(i?.viewCount ?: vid.views),
                                fmtWhen(i?.let { Vid.from(it).published } ?: vid.published, i?.textualUploadDate ?: vid.whenText),
                                "...المزيد"
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            style = G.t(14, color = G.muted), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { showDescription = true }
                        )
                        val playError = Players.mainError.value
                        val loadError = error != null && Players.loadedUrl != vid.url // ▶ may have got it since
                        if (loadError || playError != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (loadError) error!! else playError!!,
                                style = G.t(13, color = Color(0xFFFF9C9C))
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        ActionRow(vid, info, onMenu = { showMenu = true })
                        Spacer(Modifier.height(10.dp))
                    }
                }
                item(key = "comments") {
                    // like YouTube: swipe sideways through the first few comments; dots show which one
                    val c = comments
                    val top = c?.items?.take(5) ?: emptyList()
                    androidx.compose.runtime.key(vid.url) {
                        val pager = rememberPagerState { top.size }
                        Column(
                            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(G.surface)
                                .clickable { showAllComments = true }.padding(vertical = 12.dp)
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("التعليقات", style = G.t(16, FontWeight.Bold, line = 1.2f))
                                if (c != null && c.count > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(fmtCount(c.count.toLong()), style = G.t(14, color = G.muted, line = 1.2f))
                                }
                                Spacer(Modifier.weight(1f))
                                if (top.size > 1) PagerDots(top.size, pager.currentPage)
                            }
                            Spacer(Modifier.height(10.dp))
                            when {
                                c == null -> Text("بنحمّل التعليقات…", style = G.t(13, color = G.muted), modifier = Modifier.padding(horizontal = 14.dp))
                                top.isEmpty() -> Text("مفيش تعليقات", style = G.t(13, color = G.muted), modifier = Modifier.padding(horizontal = 14.dp))
                                else -> HorizontalPager(
                                    state = pager,
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    pageSpacing = 14.dp,
                                    verticalAlignment = Alignment.Top,
                                    modifier = Modifier.fillMaxWidth()
                                ) { p ->
                                    val cm = top[p]
                                    Row(
                                        Modifier.fillMaxWidth().clickable { showAllComments = true },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Avatar(cm.avatar, cm.author, 28.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(cm.text, style = G.t(14, color = G.text, line = 1.35f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                if (Players.queue.value.isNotEmpty()) item(key = "queue") { Box(Modifier.padding(horizontal = 12.dp)) { QueueCard() } }
                val related = info?.relatedItems?.filterIsInstance<StreamInfoItem>()?.map { Vid.from(it) }?.filter(Repo::isClean)
                    // under a song, songs are what you'd expect
                    ?.let { l -> if (com.ali.mushahad.next.data.Filters.isMusic(vid.title, vid.channel)) l else l.filterNot(Repo::musicHidden) } ?: emptyList()
                val (rShorts, rVids) = related.uniq().partition { it.isShort }
                items(rVids.take(4), key = { "r:" + it.url }) { r -> VideoCard(r) }
                if (rShorts.size >= 2) item(key = "rshorts") { ShortsRow(rShorts.take(12)) }
                items(rVids.drop(4), key = { "r:" + it.url }) { r -> VideoCard(r) }
                if (info == null && error == null) items(3) { Box(Modifier.padding(horizontal = 12.dp)) { RelatedSkeleton() } }
            }
            if (showDescription) DescriptionPanel(vid, info) { showDescription = false }
            if (showAllComments) CommentsPanel(vid.url, comments) { showAllComments = false }
            }
        }
        if (showMenu) WatchMenu(vid, onDescription = { showDescription = true }) { showMenu = false }
    }
}

/** «الوصف»: opens under the player like YouTube, with the numbers on top and the full text. */
@Composable
private fun DescriptionPanel(vid: Vid, info: StreamInfo?, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        PanelHeader("الوصف", onClose)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item { Text(info?.name ?: vid.title, style = G.t(19, FontWeight.Bold, line = 1.4f)) }
            item {
                Row(Modifier.fillMaxWidth()) {
                    @Composable
                    fun Stat(big: String, small: String) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(big, style = G.t(18, FontWeight.Bold, line = 1.2f))
                            Text(small, style = G.t(13, color = G.muted, line = 1.2f))
                        }
                    }
                    val likes = info?.likeCount ?: -1
                    Stat(if (likes >= 0) fmtCount(likes) else "—", "تسجيلات الإعجاب")
                    Stat(fmtCount(info?.viewCount ?: vid.views), "مشاهدة")
                    val date = info?.uploadDate?.offsetDateTime()
                    Stat(date?.year?.toString() ?: fmtWhen(vid.published, vid.whenText),
                        date?.let { "${it.dayOfMonth} ${arMonths[it.monthValue - 1]}" } ?: "")
                }
            }
            item {
                val text = info?.description?.content?.replace(Regex("<br\\s*/?>"), "\n")?.replace(Regex("<[^>]+>"), "")
                    ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.replace("&#39;", "'")?.trim().orEmpty()
                Text(
                    text.ifBlank { "مفيش وصف للفيديو ده" }, style = G.t(15, color = G.text, line = 1.5f),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(G.surface).padding(14.dp)
                )
            }
            item { ChannelRow(vid, info) }
        }
    }
}

private val arMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

@Composable
private fun PanelHeader(title: String, onClose: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = G.t(20, FontWeight.Bold, line = 1.2f), modifier = Modifier.weight(1f))
            IconBtn(Ic.CLOSE, "إغلاق", G.text, 46.dp, 24.dp, onClick = onClose)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(G.surface2))
    }
}

/** All comments, with «N رد» to open the replies under each one and more on scroll. */
@Composable
internal fun CommentsPanel(url: String, first: Repo.Comments?, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    var list by remember(url) { mutableStateOf(first?.items ?: emptyList()) }
    var next by remember(url) { mutableStateOf(first?.next) }
    var loading by remember { mutableStateOf(false) }
    val replies = remember(url) { androidx.compose.runtime.mutableStateMapOf<Int, List<Repo.Comment>>() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(first) { if (first != null && list.isEmpty()) { list = first.items; next = first.next } }
    fun loadMore() {
        val p = next ?: return
        if (loading) return
        loading = true
        scope.launch {
            try { val m = Repo.moreComments(url, p); list = list + m.items; next = m.next } catch (_: Exception) { }
            loading = false
        }
    }
    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        PanelHeader("التعليقات" + (first?.count?.takeIf { it > 0 }?.let { "  " + fmtCount(it.toLong()) } ?: ""), onClose)
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            if (first == null) item { Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text) } }
            list.forEachIndexed { i, c ->
                item(key = "c$i") {
                    CommentItem(c, 34.dp)
                    if (c.replyCount > 0 && c.repliesPage != null) {
                        val open = replies[i]
                        Text(
                            if (open == null) "${fmtCount(c.replyCount.toLong())} رد" else "إخفاء الردود",
                            style = G.t(14, FontWeight.Medium, G.blue, 1.2f),
                            modifier = Modifier.padding(start = 60.dp, bottom = 6.dp).clip(RoundedCornerShape(16.dp)).clickable {
                                if (open != null) replies.remove(i)
                                else scope.launch {
                                    try { replies[i] = Repo.moreComments(url, c.repliesPage).items } catch (_: Exception) { }
                                }
                            }.padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                        open?.forEach { r -> Box(Modifier.padding(start = 44.dp)) { CommentItem(r, 26.dp) } }
                    }
                }
            }
            if (next != null) item(key = "more") {
                LaunchedEffect(list.size) { loadMore() }
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

@Composable
private fun CommentItem(c: Repo.Comment, avatar: androidx.compose.ui.unit.Dp) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Avatar(c.avatar, c.author, avatar)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (c.pinned) Text("📌 مثبّت", style = G.t(12, color = G.muted, line = 1.2f))
            Text(
                listOf(c.author, fmtWhen(0L, c.whenText)).filter { it.isNotBlank() }.joinToString(" · "),
                style = G.t(13, color = G.muted, line = 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(c.text, style = G.t(15, color = G.text, line = 1.45f))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ic.of(Ic.LIKE), null, tint = G.text, modifier = Modifier.size(17.dp))
                if (c.likes > 0) {
                    Spacer(Modifier.width(5.dp))
                    Text(fmtCount(c.likes.toLong()), style = G.t(13, color = G.muted, line = 1.2f))
                }
                Spacer(Modifier.width(18.dp))
                Icon(Ic.of(Ic.DISLIKE), null, tint = G.text, modifier = Modifier.size(17.dp))
                if (c.hearted) {
                    Spacer(Modifier.width(18.dp))
                    Text("❤", style = G.t(14, color = G.red, line = 1.2f))
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(vid: Vid, info: StreamInfo?) {
    val channelUrl = info?.uploaderUrl ?: vid.channelUrl
    val subscribed = Store.isSubscribed(channelUrl)
    val chObj = Channel(channelUrl, info?.uploaderName ?: vid.channel, info?.let { Vid.smallest(it.uploaderAvatars) } ?: vid.avatar)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(chObj.avatar, vid.channel, 40.dp, Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { openChannel(chObj) })
        Column(Modifier.weight(1f).clickable { openChannel(chObj) }.padding(horizontal = 10.dp)) {
            Text(info?.uploaderName ?: vid.channel, style = G.t(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subs = info?.uploaderSubscriberCount ?: -1
            if (subs > 0) Text(fmtCount(subs) + " مشترك", style = G.t(13, color = G.muted))
        }
        Text(
            if (subscribed) "مشترك" else "اشترك",
            style = G.t(15, FontWeight.Medium, if (subscribed) G.text else Color.Black, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                .background(if (subscribed) G.surface2 else Color.White)
                .clickable {
                    if (channelUrl.isNotBlank()) Store.toggleSubscription(
                        Channel(channelUrl, info?.uploaderName ?: vid.channel, info?.let { Vid.smallest(it.uploaderAvatars) } ?: vid.avatar)
                    )
                }
                .padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

/**
 * YouTube's single row under the title: channel picture + subscribe, then icons only —
 * like · dislike · share · download · ⋯ (save, «إخفاء المزيكا» and the description live in ⋯).
 */
@Composable
private fun ActionRow(vid: Vid, info: StreamInfo?, onMenu: () -> Unit) {
    val context = LocalContext.current
    val channelUrl = info?.uploaderUrl ?: vid.channelUrl
    val ch = Channel(channelUrl, info?.uploaderName ?: vid.channel, info?.let { Vid.smallest(it.uploaderAvatars) } ?: vid.avatar)
    val subscribed = Store.isSubscribed(channelUrl)
    val liked = Store.liked.contains(vid.url)
    val disliked = Store.disliked.contains(vid.url)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Avatar(ch.avatar, ch.name, 36.dp, Modifier.clip(CircleShape).clickable(onClickLabel = ch.name) { openChannel(ch) })
        Spacer(Modifier.width(8.dp))
        Text(
            if (subscribed) "مشترك" else "اشترك",
            style = G.t(14, FontWeight.Medium, if (subscribed) G.text else Color.Black, 1.2f), maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(18.dp))
                .background(if (subscribed) G.surface2 else Color.White)
                .clickable { if (channelUrl.isNotBlank()) Store.toggleSubscription(ch) }
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
        Spacer(Modifier.weight(1f))
        IconBtn(Ic.LIKE, "أعجبني", G.text, 42.dp, 23.dp, filled = liked) {
            if (!liked) com.ali.mushahad.next.data.Taste.liked(vid)
            Store.toggleLike(vid.url, vid)
        }
        IconBtn(Ic.DISLIKE, "لم يعجبني", G.text, 42.dp, 23.dp, filled = disliked) { Store.toggleDislike(vid) }
        IconBtn(Ic.SHARE, "مشاركة", G.text, 42.dp, 23.dp) {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vid.title + "\n" + vid.url), "مشاركة"))
        }
        DownloadButton(vid)
        IconBtn(Ic.MORE_H, "خيارات أخرى", G.text, 42.dp, 24.dp, onClick = onMenu)
    }
}

/** Download as one icon: a ring fills up while it downloads, a ✓ when it's on the phone. */
@Composable
private fun DownloadButton(vid: Vid) {
    val dl = com.ali.mushahad.next.data.Downloads.anyFor(vid.url)
    val state = dl?.state
    val done = state == "done"
    val busy = state != null && state != "done" && state != "failed"
    Box(
        Modifier.size(42.dp).clip(CircleShape).clickable(onClickLabel = if (done) "متنزّل" else "تنزيل") {
            if (done) AppState.openDownloads() else AppState.downloadFor.value = vid
        },
        contentAlignment = Alignment.Center
    ) {
        when {
            done -> Icon(Ic.of(Ic.CHECK), "متنزّل", tint = G.text, modifier = Modifier.size(23.dp))
            busy -> {
                CircularProgressIndicator(
                    progress = { dl?.progress ?: 0f }, modifier = Modifier.size(30.dp),
                    color = G.text, strokeWidth = 2.dp, trackColor = G.surface2
                )
                Icon(Ic.of(Ic.DOWNLOAD), "بيتنزّل", tint = G.text, modifier = Modifier.size(15.dp))
            }
            else -> Icon(Ic.of(Ic.DOWNLOAD), "تنزيل", tint = G.text, modifier = Modifier.size(23.dp))
        }
    }
}

/** ⋯ under the video: what didn't fit in the row. */
@Composable
private fun WatchMenu(vid: Vid, onDescription: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val noMusic by Store.noMusic
    val inList = Store.isSaved(vid.url) || Store.playlists.any { p -> p.items.any { it.url == vid.url } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable(onClick = onClose))
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF2212121))
                .swallowTouches().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp, start = 8.dp, end = 8.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.muted))
            Spacer(Modifier.height(8.dp))
            MenuRow(Ic.SAVE, if (inList) "محفوظ (غيّر القوايم)" else "حفظ", filled = inList) {
                onClose(); AppState.addToPlaylist.value = vid
            }
            // stays open so you see it switch
            MenuRow(Ic.MUSIC_OFF, if (noMusic) "إخفاء فيديوهات المزيكا · مفعّل" else "إخفاء فيديوهات المزيكا · متوقف", highlight = noMusic) {
                toggleHideMusic(context)
            }
            MenuRow(Ic.MENU, "الوصف") { onClose(); onDescription() }
        }
    }
}

@Composable
private fun MenuRow(path: String, label: String, filled: Boolean = false, highlight: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ic.of(path, filled = filled), null, tint = if (highlight) G.accent else G.text, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = G.t(15, if (highlight) FontWeight.SemiBold else FontWeight.Normal, G.text))
    }
}

/** «بنكمّل من 12:34 · من الأول», for a few seconds after a video carries on from where you stopped. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ResumedChip() {
    val from = Players.resumedFrom.value ?: return
    LaunchedEffect(from, Players.loadedUrl) {
        kotlinx.coroutines.delay(8000)
        Players.resumedFrom.value = null
    }
    if (Players.loadedUrl == null) return
    Row(
        Modifier.align(Alignment.TopCenter).padding(top = 56.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xCC000000))
            .clickable { Players.fromStart() }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("بنكمّل من ${fmtDuration(from / 1000)}", style = G.t(13, color = Color.White, line = 1.2f))
        Spacer(Modifier.width(12.dp))
        Text("من الأول", style = G.t(13, FontWeight.Bold, G.accent, 1.2f))
    }
}

/** The little dots over the comments card; the current one is a longer pill. */
@Composable
private fun PagerDots(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier.height(5.dp).width(if (i == current) 14.dp else 5.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (i == current) G.text else G.muted.copy(alpha = 0.5f))
            )
        }
    }
}

@Composable
fun RelatedRow(v: Vid, onClick: () -> Unit = { openVideo(v) }) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Img(v.thumb, Modifier.fillMaxSize())
            DurationBadge(v.duration, v.isLive)
            WatchedBar(v.url)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(v.title, style = G.t(13, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(v.channel, style = G.t(11, color = G.muted), maxLines = 1)
            Text(metaLine(v), style = G.t(11, color = G.muted), maxLines = 2)
        }
        IconBtn(Ic.MORE_V, "خيارات أخرى", G.muted, 34.dp, 18.dp) { AppState.sheetFor.value = v }
    }
}

@Composable
private fun RelatedSkeleton() {
    val c = G.surface2.copy(alpha = 0.6f)
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(c))
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 4.dp)) {
            Box(Modifier.fillMaxWidth(0.95f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c))
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c))
            Spacer(Modifier.height(9.dp))
            Box(Modifier.fillMaxWidth(0.45f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(c))
        }
    }
}

/** «من قايمة …» box: where you are in the playlist and what plays next. */
@Composable
private fun QueueCard() {
    val q = Players.queue.value
    val i = Players.queueIndex.value
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(G.surface).border(1.dp, G.accentSoft, RoundedCornerShape(16.dp))) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.of(Ic.PLAYLIST), null, tint = G.accent, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(Players.queueName.value, style = G.t(14, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val nextTitle = q.getOrNull(i + 1)?.title
                Text(
                    "${i + 1} من ${q.size}" + (nextTitle?.let { " · التالي: $it" } ?: " · آخر فيديو"),
                    style = G.t(11, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Ic.of(Ic.CHEV_DOWN), null, tint = G.muted, modifier = Modifier.size(20.dp).then(if (expanded) Modifier.graphicsLayer { rotationZ = 180f } else Modifier))
        }
        if (expanded) {
            q.forEachIndexed { k, v ->
                Row(
                    Modifier.fillMaxWidth().background(if (k == i) G.accentSoft else Color.Transparent)
                        .clickable { Players.queueIndex.value = k; Players.playVid(v) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (k == i) "▶" else "${k + 1}", style = G.t(11, color = if (k == i) G.accent else G.muted), modifier = Modifier.width(24.dp))
                    Box(Modifier.width(88.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) { Img(v.thumb, Modifier.fillMaxSize()) }
                    Text(v.title, style = G.t(12, if (k == i) FontWeight.Bold else FontWeight.Normal), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}
