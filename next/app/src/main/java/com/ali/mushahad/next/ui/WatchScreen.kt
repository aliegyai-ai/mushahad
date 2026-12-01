package com.ali.mushahad.next.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { releaseOrientation(context) }
    }

    LaunchedEffect(vid.url) {
        // downloaded: start right away from the phone, details load if there's internet
        if (Players.loadedUrl != vid.url && com.ali.mushahad.next.data.Downloads.doneFor(vid.url) != null) {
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
            if (com.ali.mushahad.next.data.Downloads.doneFor(vid.url) == null) error = e.message ?: "خطأ"
        }
        try { comments = Repo.comments(vid.url) } catch (_: Exception) { }
    }

    Box(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        if (landscape) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                PlayerSurface(player, Modifier.fillMaxSize())
                PlayerControls(player, landscape = true, onMinimize = { AppState.watchOpen.value = false }, modifier = Modifier.fillMaxSize())
            }
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            // pinned player: always a 16:9 box at the top, the page scrolls under it
            Box(Modifier.statusBarsPadding().fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                Img(vid.thumb, Modifier.fillMaxSize())
                PlayerSurface(player, Modifier.fillMaxSize())
                if (info == null && error == null && com.ali.mushahad.next.data.Downloads.doneFor(vid.url) == null) {
                    CircularProgressIndicator(color = G.accent, modifier = Modifier.align(Alignment.Center).size(40.dp))
                }
                PlayerControls(player, landscape = false, onMinimize = { AppState.watchOpen.value = false }, modifier = Modifier.fillMaxSize())
            }
            LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(vid.title, style = G.t(17, FontWeight.SemiBold, line = 1.5f))
                    Spacer(Modifier.height(4.dp))
                    val i = info
                    Text(
                        listOf(metaLine(i?.viewCount ?: vid.views, i?.let { Vid.from(it).published } ?: vid.published, i?.textualUploadDate ?: vid.whenText), "...المزيد").joinToString(" · "),
                        style = G.t(12, color = G.muted),
                        modifier = Modifier.clickable { showDescription = !showDescription }
                    )
                    if (showDescription && i != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            i.description?.content?.replace(Regex("<br\\s*/?>"), "\n")?.replace(Regex("<[^>]+>"), "") ?: "",
                            style = G.t(13, color = G.text2),
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(G.surface).padding(12.dp)
                        )
                    }
                    val playError = Players.mainError.value
                    if (error != null || playError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (error != null) "معرفناش نجيب الفيديو ده. اتأكد من النت وجرّب تاني." else playError!!,
                            style = G.t(13, color = Color(0xFFFF9C9C))
                        )
                    }
                }
                item { ChannelRow(vid, info) }
                item { ActionPills(vid, info) }
                item {
                    val c = comments
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(G.surface)
                            .clickable { showAllComments = !showAllComments }.padding(12.dp)
                    ) {
                        Text(
                            "التعليقات" + (if (c != null && c.count > 0) "  " + fmtCount(c.count.toLong()) else ""),
                            style = G.t(14, FontWeight.SemiBold)
                        )
                        val shown = when {
                            c == null -> emptyList()
                            showAllComments -> c.items
                            else -> c.items.take(1)
                        }
                        if (c == null) Text("بنحمّل التعليقات…", style = G.t(12, color = G.muted))
                        shown.forEach { cm ->
                            Spacer(Modifier.height(8.dp))
                            Row {
                                Avatar(cm.avatar, cm.author, 26.dp)
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text(cm.author, style = G.t(11, color = G.muted))
                                    Text(cm.text, style = G.t(13, color = G.text2), maxLines = if (showAllComments) 20 else 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if (Players.queue.value.isNotEmpty()) item { QueueCard() }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("التالي", style = G.t(15, FontWeight.Bold), modifier = Modifier.weight(1f))
                        Text("تشغيل تلقائي", style = G.t(12, color = G.muted))
                        Spacer(Modifier.width(6.dp))
                        androidx.compose.material3.Switch(
                            checked = Store.autoplay.value, onCheckedChange = { Store.setAutoplay(context, it) },
                            colors = androidx.compose.material3.SwitchDefaults.colors(checkedThumbColor = G.accentInk, checkedTrackColor = G.accent)
                        )
                    }
                }
                val related = info?.relatedItems?.filterIsInstance<StreamInfoItem>()?.map { Vid.from(it) }?.filter(Repo::isClean) ?: emptyList()
                items(related.uniq(), key = { "r:" + it.url }) { r -> RelatedRow(r) }
                if (info == null && error == null) items(4) { RelatedSkeleton() }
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
        Avatar(chObj.avatar, vid.channel, 38.dp, Modifier.clip(androidx.compose.foundation.shape.CircleShape).clickable { openChannel(chObj) })
        Column(Modifier.weight(1f).clickable { openChannel(chObj) }.padding(horizontal = 10.dp)) {
            Text(info?.uploaderName ?: vid.channel, style = G.t(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subs = info?.uploaderSubscriberCount ?: -1
            if (subs > 0) Text(fmtCount(subs) + " مشترك", style = G.t(11, color = G.muted))
        }
        Text(
            if (subscribed) "مشترك" else "اشترك",
            style = G.t(13, FontWeight.Bold, if (subscribed) G.text else G.accentInk, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(18.dp))
                .background(if (subscribed) G.surface2 else G.accent)
                .clickable {
                    if (channelUrl.isNotBlank()) Store.toggleSubscription(
                        Channel(channelUrl, info?.uploaderName ?: vid.channel, info?.let { Vid.smallest(it.uploaderAvatars) } ?: vid.avatar)
                    )
                }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ActionPills(vid: Vid, info: StreamInfo?) {
    val context = LocalContext.current
    val liked = Store.liked.contains(vid.url)
    val saved = Store.isSaved(vid.url)
    val noMusic by Store.noMusic
    data class P(val path: String, val label: String, val on: Boolean, val tap: () -> Unit)
    val dl = com.ali.mushahad.next.data.Downloads.anyFor(vid.url)
    val pills = listOf(
        P(Ic.MUSIC_OFF, "بدون موسيقى", noMusic) { Store.setNoMusic(context, !noMusic) },
        P(Ic.LIKE, info?.likeCount?.takeIf { it >= 0 }?.let { fmtCount(it) } ?: "أعجبني", liked) { if (!liked) com.ali.mushahad.next.data.Taste.liked(vid); Store.toggleLike(vid.url) },
        P(Ic.DOWNLOAD, when (dl?.state) { "done" -> "متنزّل"; null -> "تنزيل"; "failed" -> "تنزيل"; else -> "بيتنزّل ${((dl?.progress ?: 0f) * 100).toInt()}%" }, dl?.state == "done") {
            if (dl?.state == "done") AppState.downloadsOpen.value = true else AppState.downloadFor.value = vid
        },
        P(Ic.SHARE, "مشاركة", false) {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vid.title + "\n" + vid.url), "مشاركة"))
        },
        P(Ic.SAVE, if (saved || Store.playlists.any { p -> p.items.any { it.url == vid.url } }) "محفوظ" else "حفظ",
            saved || Store.playlists.any { p -> p.items.any { it.url == vid.url } }) { AppState.addToPlaylist.value = vid }
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(pills) { p ->
            Row(
                Modifier.clip(RoundedCornerShape(17.dp))
                    .background(if (p.on) G.accentSoft else G.surface2)
                    .then(if (p.on) Modifier.border(1.dp, G.accent, RoundedCornerShape(17.dp)) else Modifier)
                    .clickable(onClick = p.tap).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ic.of(p.path), null, tint = if (p.on) G.accent else G.text, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(p.label, style = G.t(13, FontWeight.SemiBold, if (p.on) G.accent else G.text, 1.2f))
            }
        }
    }
}

@Composable
fun RelatedRow(v: Vid, onClick: () -> Unit = { openVideo(v) }) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Img(v.thumb, Modifier.fillMaxSize())
            DurationBadge(v.duration, v.isLive)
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
