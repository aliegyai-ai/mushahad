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
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen() {
    var feed by AppState.subsFeed
    var refresh by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<String?>(null) }          // channel key picked in the row
    var pickedVids by remember { mutableStateOf<List<Vid>?>(null) }
    // kept for 10 minutes, so switching tabs doesn't fetch every channel again
    LaunchedEffect(Store.subscriptions.size, refresh) {
        val count = Store.subscriptions.size
        val now = android.os.SystemClock.elapsedRealtime()
        if (refresh == 0 && !feed.isNullOrEmpty() && AppState.subsFeedCount == count && now - AppState.subsFeedAt < 10 * 60_000L) return@LaunchedEffect
        val fresh = try { Repo.subscriptionsFeed() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
        // no internet: keep showing what we had
        if (fresh.isNotEmpty() || feed == null || count == 0) feed = fresh
        if (fresh.isNotEmpty()) { AppState.subsFeedAt = now; AppState.subsFeedCount = count }
        refreshing = false
    }
    val f = feed
    // channels ordered by their newest video (live ones first); channels with nothing new go last
    val subs = remember(f, Store.subscriptions.size) {
        val latest = HashMap<String, Long>()
        val live = HashSet<String>()
        f?.forEach { v ->
            val k = Store.channelKey(v.channelUrl)
            if (v.isLive) live += k
            if (v.published > (latest[k] ?: 0L)) latest[k] = v.published
        }
        Store.subscriptions.toList().uniq().sortedWith(
            compareByDescending<com.ali.mushahad.next.data.Channel> { Store.channelKey(it.url) in live }
                .thenByDescending { latest[Store.channelKey(it.url)] ?: 0L }
        )
    }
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
                    val on = picked == key
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(84.dp).clip(RoundedCornerShape(12.dp)).clickable {
                            showAll = false
                            if (on) { picked = null; pickedVids = null } else { picked = key; pickedVids = null }
                        }.padding(vertical = 2.dp)
                    ) {
                        Box {
                            Box(
                                Modifier.size(80.dp).then(if (on) Modifier.border(2.5.dp, G.text, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center
                            ) { Avatar(ch.avatar, ch.name, if (on) 68.dp else 74.dp) }
                            val dot = if (key in liveKeys) G.red else if (key in newKeys) G.blue else null
                            if (dot != null) {
                                Box(
                                    Modifier.align(AbsoluteAlignment.BottomLeft).size(20.dp)
                                        .border(3.dp, G.bg, CircleShape).padding(3.dp).clip(CircleShape).background(dot)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(ch.name, style = G.t(14, if (on) FontWeight.Medium else FontWeight.Normal, if (on) G.text else G.muted, 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                item(key = "all") {
                    Box(
                        Modifier.height(80.dp).clip(RoundedCornerShape(12.dp)).clickable { showAll = !showAll; picked = null; pickedVids = null }.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(if (showAll) "الفيديوهات" else "الكل", style = G.t(16, FontWeight.Medium, G.blue, 1.2f)) }
                }
            }
        }
        val pickedCh = subs.firstOrNull { Store.channelKey(it.url) == picked }
        if (pickedCh != null) {
            LaunchedEffect(picked) {
                val have = f?.filter { Store.channelKey(it.channelUrl) == picked }.orEmpty()
                pickedVids = have.ifEmpty { null }
                val more = try { Repo.channelVideos(pickedCh).filter { !it.isShort } } catch (_: Exception) { emptyList() }
                pickedVids = (have + more).map { it.copy(avatar = it.avatar.ifBlank { pickedCh.avatar }) }.distinctBy { it.url }.sortedByDescending { it.published }
            }
        }
        when {
            pickedCh != null -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                item(key = "go") {
                    Row(
                        Modifier.padding(start = 16.dp, top = 10.dp).clip(RoundedCornerShape(24.dp)).background(G.surface2)
                            .clickable { openChannel(pickedCh) }.padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ic.of(Ic.YOU), null, tint = G.text, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("الانتقال إلى القناة", style = G.t(16, FontWeight.Medium, line = 1.2f))
                    }
                }
                val pv = pickedVids
                if (pv == null) item(key = "wait") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text) }
                } else items(pv, key = { "p:" + it.url }) { v -> VideoCard(v) }
            }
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
            f.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("معرفناش نجيب فيديوهات قنواتك", style = G.t(16, FontWeight.Medium))
                Spacer(Modifier.height(16.dp))
                Text("تحديث", style = G.t(14, FontWeight.Medium, G.accentInk, 1.2f),
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.text).clickable { feed = null; refresh++ }.padding(horizontal = 20.dp, vertical = 9.dp))
            }
            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = refreshing, onRefresh = { refreshing = true; refresh++ }, modifier = Modifier.fillMaxSize()
            ) { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(f.uniq().sortedByDescending { it.published }, key = { "f:" + it.url }) { v -> VideoCard(v) }
            } }
        }
    }
}

/** «مباشر»: live streams going on now. */
@Composable
fun LiveScreen() = VideoListTab(AppState.liveList, "مفيش بث مباشر دلوقتي") { Repo.live() }

/** «موسيقى»: what's trending in music in Egypt (♪ next to the time, like YouTube). */
@Composable
fun MusicScreen() = VideoListTab(AppState.musicList, "معرفناش نجيب الموسيقى دلوقتي", music = true) {
    Repo.kiosk("trending_music")
}

/** «بودكاست»: trending podcast episodes. */
@Composable
fun PodcastsScreen() = VideoListTab(AppState.podcastList, "معرفناش نجيب البودكاست دلوقتي", header = "حلقات بودكاست رائجة") {
    Repo.kiosk("trending_podcasts_episodes")
}

/**
 * A tab that is one list of big video cards. It loads once per session (kept in [state]);
 * «تحديث» clears it, which loads it again.
 */
@Composable
private fun VideoListTab(
    state: androidx.compose.runtime.MutableState<List<Vid>?>,
    emptyTitle: String,
    header: String? = null,
    music: Boolean = false,
    load: suspend () -> List<Vid>
) {
    val list by state
    // keyed on «is it empty» so «تحديث» (which sets it back to null) loads again
    LaunchedEffect(list == null) {
        if (state.value == null) state.value = try { load() } catch (_: Exception) { emptyList() }
    }
    val l = list
    when {
        l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.text) }
        l.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(emptyTitle, style = G.t(16, FontWeight.Medium))
            Spacer(Modifier.height(8.dp))
            Text("جرّب تاني بعد شوية", style = G.t(14, color = G.muted))
            Spacer(Modifier.height(16.dp))
            Text("تحديث", style = G.t(14, FontWeight.Medium, G.accentInk, 1.2f),
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.text).clickable { state.value = null }.padding(horizontal = 20.dp, vertical = 9.dp))
        }
        else -> LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (header != null) item(key = "header") {
                Text(header, style = G.t(20, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            items(l.uniq(), key = { "l:" + it.url }) { v -> VideoCard(v, music = music) }
        }
    }
}

/** An «استكشف» list on its own page (e.g. «ألعاب فيديو»): YouTube's trending list for that kind. */
@Composable
fun ExploreScreen(title: String, kioskId: String) {
    val state = remember(kioskId) { mutableStateOf<List<Vid>?>(null) }
    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        PageTopBar(title) { AppState.exploreOpen.value = null }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            VideoListTab(state, "معرفناش نجيب «$title» دلوقتي") { Repo.kiosk(kioskId) }
        }
    }
}

/**
 * «المزيد»: like YouTube's list — first «استكشف» (YouTube's trending lists we can show without an account),
 * then shortcuts to your own stuff.
 */
@Composable
fun MoreScreen() {
    // only the lists this version of the YouTube library actually has
    val explore = remember {
        listOf(Triple(Ic.GAMING, "ألعاب فيديو", "gaming"), Triple(Ic.MOVIE, "أفلام ومسلسلات", "movie"))
            .mapNotNull { (icon, label, part) -> Repo.kioskId(part)?.let { id -> MoreItem(icon, label) { AppState.exploreOpen.value = label to id } } }
    }
    val mine = listOf(
        MoreItem(Ic.HISTORY, "السجل") { AppState.libraryOpen.value = "history" },
        MoreItem(Ic.DOWNLOAD, "التنزيلات") { AppState.openDownloads() },
        MoreItem(Ic.PLAYLIST, "قوايم التشغيل") { AppState.tab.value = Tab.YOU },
        MoreItem(Ic.SAVE, "المحفوظة") { AppState.libraryOpen.value = "saved" },
        MoreItem(Ic.LIKE, "فيديوهات أعجبتك") { AppState.libraryOpen.value = "liked" },
        MoreItem(Ic.SETTINGS, "الإعدادات") { AppState.settingsOpen.value = true }
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp)) {
        if (explore.isNotEmpty()) {
            item { MoreTitle("استكشف") }
            items(explore) { MoreLine(it) }
            item { Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(G.line)) }
        }
        item { MoreTitle("مكتبتك") }
        items(mine) { MoreLine(it) }
    }
}

private class MoreItem(val icon: String, val label: String, val go: () -> Unit)

@Composable
private fun MoreTitle(t: String) {
    Text(t, style = G.t(18, FontWeight.Bold, line = 1.2f), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun MoreLine(r: MoreItem) {
    Row(
        Modifier.fillMaxWidth().clickable { r.go() }.padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ic.of(r.icon), null, tint = G.text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Text(r.label, style = G.t(17, color = G.text, line = 1.2f))
    }
}
