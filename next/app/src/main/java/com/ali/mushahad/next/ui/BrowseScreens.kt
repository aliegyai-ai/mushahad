package com.ali.mushahad.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid

/** «الاشتراكات»: a row of round channels (blue dot = new today, red = live), then their videos. */
@Composable
fun SubscriptionsScreen() {
    var feed by remember { mutableStateOf<List<Vid>?>(null) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(Store.subscriptions.size) {
        feed = try { Repo.subscriptionsFeed() } catch (_: Exception) { emptyList() }
    }
    val subs = Store.subscriptions.toList().uniq()
    val f = feed
    val now = System.currentTimeMillis()
    val newKeys = remember(f) { f?.filter { it.published > 0 && now - it.published < 24 * 3600_000L }?.map { Store.channelKey(it.channelUrl) }?.toSet() ?: emptySet() }
    val liveKeys = remember(f) { f?.filter { it.isLive }?.map { Store.channelKey(it.channelUrl) }?.toSet() ?: emptySet() }

    Column(Modifier.fillMaxSize()) {
        if (subs.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(subs, key = { "ch:" + Store.channelKey(it.url) }) { ch ->
                    val key = Store.channelKey(ch.url)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(84.dp).clip(RoundedCornerShape(12.dp)).clickable { openChannel(ch) }.padding(vertical = 2.dp)
                    ) {
                        Box {
                            Avatar(ch.avatar, ch.name, 74.dp)
                            val dot = if (key in liveKeys) G.red else if (key in newKeys) G.blue else null
                            if (dot != null) {
                                Box(
                                    Modifier.align(AbsoluteAlignment.BottomLeft).size(20.dp)
                                        .border(3.dp, G.bg, CircleShape).padding(3.dp).clip(CircleShape).background(dot)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(ch.name, style = G.t(14, color = G.text, line = 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item(key = "all") {
                    Box(
                        Modifier.height(74.dp).clip(RoundedCornerShape(12.dp)).clickable { showAll = !showAll }.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(if (showAll) "الفيديوهات" else "الكل", style = G.t(16, FontWeight.Medium, G.blue, 1.2f)) }
                }
            }
        }
        when {
            subs.isEmpty() -> Text(
                "لسه مش مشترك في قنوات. اشترك من صفحة أي قناة، أو استورد اشتراكاتك من صفحة «أنت».",
                style = G.t(14, color = G.muted), modifier = Modifier.padding(20.dp)
            )
            showAll -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(subs, key = { "all:" + Store.channelKey(it.url) }) { ch ->
                    Row(Modifier.fillMaxWidth().clickable { openChannel(ch) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(ch.avatar, ch.name, 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(ch.name, style = G.t(16, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
            f == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text) }
            else -> LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(f.uniq().sortedByDescending { it.published }, key = { "f:" + it.url }) { v -> VideoCard(v) }
            }
        }
    }
}

/** «مباشر»: live streams going on now. */
@Composable
fun LiveScreen() {
    val list by AppState.liveList
    LaunchedEffect(Unit) {
        if (AppState.liveList.value == null) {
            AppState.liveList.value = try { Repo.live() } catch (_: Exception) { emptyList() }
        }
    }
    val l = list
    when {
        l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text) }
        l.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("مفيش بث مباشر دلوقتي", style = G.t(16, FontWeight.Medium))
            Spacer(Modifier.height(8.dp))
            Text("جرّب تاني بعد شوية", style = G.t(14, color = G.muted))
            Spacer(Modifier.height(16.dp))
            Text("تحديث", style = G.t(14, FontWeight.Medium, G.accentInk, 1.2f),
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.text).clickable { AppState.liveList.value = null }.padding(horizontal = 20.dp, vertical = 9.dp))
        }
        else -> LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            items(l.uniq(), key = { "l:" + it.url }) { v -> VideoCard(v) }
        }
    }
}

/** «المزيد»: shortcuts to your own stuff. */
@Composable
fun MoreScreen() {
    data class Row(val icon: String, val label: String, val go: () -> Unit)
    val rows = listOf(
        Row(Ic.HISTORY, "السجل") { AppState.tab.value = Tab.YOU },
        Row(Ic.DOWNLOAD, "التنزيلات") { AppState.downloadsOpen.value = true },
        Row(Ic.PLAYLIST, "قوايم التشغيل") { AppState.tab.value = Tab.YOU },
        Row(Ic.SAVE, "المحفوظات") { AppState.tab.value = Tab.YOU },
        Row(Ic.LIKE, "فيديوهات أعجبتك") { AppState.tab.value = Tab.YOU },
        Row(Ic.SETTINGS, "الإعدادات") { AppState.tab.value = Tab.YOU }
    )
    Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
        rows.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clickable { r.go() }.padding(horizontal = 16.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ic.of(r.icon), null, tint = G.text, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(18.dp))
                Text(r.label, style = G.t(18, color = G.text, line = 1.2f))
            }
        }
    }
}
