package com.ali.mushahad.next.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.Channel
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.data.Vid
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ Search

private val SEARCH_FILTERS = listOf("" to "الكل", "videos" to "فيديوهات", "channels" to "قنوات", "playlists" to "قوايم")

@Composable
fun SearchScreen() {
    var query by AppState.searchQuery
    var result by AppState.searchResult
    var asked by AppState.searchedFor
    var filter by AppState.searchFilter
    /** You're writing: show suggestions (or old searches) instead of the results. */
    var typing by remember { mutableStateOf(result == null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var moreFailed by remember { mutableStateOf(false) }
    var moreTry by remember { mutableStateOf(0) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val keyboard = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // back from a result: keep the keyboard away
    LaunchedEffect(Unit) { if (result == null) focus.requestFocus() }

    fun run(q: String) {
        val words = q.trim()
        if (words.isEmpty()) return
        query = words
        asked = words
        typing = false
        loading = true
        failed = false
        moreFailed = false
        keyboard.clearFocus()
        Store.addSearch(words)
        job?.cancel() // a slow older search must not replace this one
        job = scope.launch {
            val r = try { Repo.search(words, filter) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            failed = r == null
            result = r
            loading = false
        }
    }

    // suggestions while you type, once you stop for a moment
    LaunchedEffect(query, typing) {
        if (!typing || query.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(250)
        suggestions = try { Repo.suggestions(query.trim()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.BACK, "رجوع") { AppState.searchOpen.value = false }
            Row(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).background(G.surface2).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("ابحث في مُشاهَد", style = G.t(14, color = G.muted))
                    BasicTextField(
                        value = query, onValueChange = { if (it != query) { query = it; typing = true } }, singleLine = true,
                        textStyle = G.t(14), cursorBrush = SolidColor(G.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { run(query) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }
                if (query.isNotEmpty()) IconBtn(Ic.CLOSE, "امسح", G.muted, 34.dp, 17.dp) { query = ""; typing = true; focus.requestFocus() }
            }
            IconBtn(Ic.SEARCH, "بحث") { run(query) }
        }
        val r = result
        if (typing) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 24.dp)) {
                if (query.isBlank()) {
                    items(Store.searches.toList(), key = { "q:" + it }) { t ->
                        SearchLine(Ic.HISTORY, t, onRemove = { Store.removeSearch(t) }) { run(t) }
                    }
                    if (Store.searches.isNotEmpty()) item(key = "clear") {
                        Text("امسح سجل البحث", style = G.t(13, FontWeight.Medium, G.muted, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { Store.clearSearches() }.padding(horizontal = 10.dp, vertical = 12.dp))
                    }
                } else {
                    val before = Store.searches.filter { it.startsWith(query.trim(), ignoreCase = true) }.take(3)
                    items(before, key = { "q:" + it }) { t -> SearchLine(Ic.HISTORY, t, onRemove = { Store.removeSearch(t) }) { run(t) } }
                    items(suggestions.filter { it !in before }, key = { "s:" + it }) { t -> SearchLine(Ic.SEARCH, t) { run(t) } }
                }
            }
            return@Column
        }
        if (asked.isNotBlank()) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SEARCH_FILTERS) { (id, label) -> TabChip(label, filter == id) { if (filter != id) { filter = id; run(asked) } } }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
            failed -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("معرفناش ندوّر دلوقتي. اتأكد من النت.", style = G.t(15, FontWeight.Medium))
                Spacer(Modifier.height(14.dp))
                Text("جرّب تاني", style = G.t(14, FontWeight.Medium, G.accentInk, 1.2f),
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.accent).clickable { run(asked) }.padding(horizontal = 20.dp, vertical = 9.dp))
            }
            r == null -> { }
            r.channels.isEmpty() && r.videos.isEmpty() && r.playlists.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("مفيش نتايج", style = G.t(15, color = G.muted))
            }
            else -> androidx.compose.runtime.key(asked, filter) {
                val list = androidx.compose.foundation.lazy.rememberLazyListState()
                val nearEnd by remember {
                    androidx.compose.runtime.derivedStateOf {
                        val i = list.layoutInfo
                        (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 5
                    }
                }
                // more results as you get near the end
                LaunchedEffect(nearEnd, r.next, moreTry) {
                    val page = r.next ?: return@LaunchedEffect
                    if (!nearEnd || moreFailed) return@LaunchedEffect
                    try {
                        val m = Repo.search(asked, filter, page)
                        val videos = (r.videos + m.videos).distinctBy { it.url }
                        val channels = (r.channels + m.channels).distinctBy { it.url }
                        val lists = (r.playlists + m.playlists).distinctBy { it.url }
                        val grew = videos.size > r.videos.size || channels.size > r.channels.size || lists.size > r.playlists.size
                        result = r.copy(videos = videos, channels = channels, playlists = lists, next = if (grew) m.next else null)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        moreFailed = true
                    }
                }
                LazyColumn(state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (r.suggestion.isNotBlank()) item(key = "fix") {
                        Text(
                            if (r.corrected) "دي نتايج «${r.suggestion}»" else "هل تقصد «${r.suggestion}»؟",
                            style = G.t(14, FontWeight.Medium, if (r.corrected) G.muted else G.accent),
                            modifier = Modifier.clickable(enabled = !r.corrected) { run(r.suggestion) }.padding(vertical = 4.dp)
                        )
                    }
                    // in «الكل» a few channels and playlists are enough; they have their own chips
                    val all = filter.isEmpty()
                    items(if (all) r.channels.uniq().take(3) else r.channels.distinctBy { it.url }, key = { "c:" + it.url }) { ch -> ChannelResult(ch) }
                    val vids = r.videos.uniq()
                    items(vids.take(6), key = { "v:" + it.url }) { v -> RelatedRow(v) }
                    items(r.playlists.distinctBy { it.url }.let { if (all) it.take(3) else it }, key = { "l:" + it.url }) { p -> PlaylistResult(p) }
                    items(vids.drop(6), key = { "v:" + it.url }) { v -> RelatedRow(v) }
                    if (r.next != null) item(key = "more") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (moreFailed) Text("معرفناش نجيب الباقي. دوس وجرّب تاني", style = G.t(14, FontWeight.Medium, G.accent),
                                modifier = Modifier.clickable { moreFailed = false; moreTry++ }.padding(8.dp))
                            else CircularProgressIndicator(color = G.accent, modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }
}

/** One old search or suggestion. */
@Composable
private fun SearchLine(icon: String, text: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.of(icon), null, tint = G.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = G.t(15), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        if (onRemove != null) IconBtn(Ic.CLOSE, "شيله من السجل", G.muted, 40.dp, 16.dp, onClick = onRemove)
    }
}

@Composable
private fun PlaylistResult(p: com.ali.mushahad.next.data.RemotePlaylist) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openPlaylist(PlaylistRef(remote = p)) }) {
        PlaylistCard("", "", p.thumb, p.count.toInt(), width = 160.dp) { openPlaylist(PlaylistRef(remote = p)) }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 4.dp)) {
            Text(p.name, style = G.t(13, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf("قايمة تشغيل", p.uploader).filter { it.isNotBlank() }.joinToString(" · "), style = G.t(11, color = G.muted), maxLines = 1)
        }
    }
}

@Composable
private fun ChannelResult(ch: Channel) {
    val subbed = Store.isSubscribed(ch.url)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(G.surface).clickable { openChannel(ch) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(ch.avatar, ch.name, 52.dp)
        Text(ch.name, style = G.t(15, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        Text(
            if (subbed) "مشترك" else "اشترك",
            style = G.t(13, FontWeight.Bold, if (subbed) G.text else G.accentInk, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (subbed) G.surface2 else G.accent)
                .clickable { Store.toggleSubscription(ch) }.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

// ------------------------------------------------------------------ You

/** A page's own top bar (settings, library lists, «استكشف»): back, then the title. */
@Composable
fun PageTopBar(title: String, sub: String? = null, onBack: () -> Unit) {
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Ic.BACK, "رجوع", G.text, 44.dp, 22.dp, onClick = onBack)
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = G.t(20, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = G.t(12, color = G.muted))
        }
    }
}

/**
 * «أنت», laid out like YouTube's: search and ⚙ at the top, who you are, your history in a row,
 * your playlists, then «المكتبة» (liked, saved, downloads). The settings live on their own page now.
 */
@Composable
fun YouScreen() {
    val context = LocalContext.current
    var crash by remember { mutableStateOf(java.io.File(context.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText()) }
    val likedList = remember(Store.liked.size) { Store.likedVideos() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        // search and settings on the left (YouTube's spot in Arabic)
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconBtn(Ic.SEARCH, "بحث", G.text, 46.dp, 24.dp) { AppState.openSearch() }
                IconBtn(Ic.SETTINGS, "الإعدادات", G.text, 46.dp, 24.dp) { AppState.settingsOpen.value = true }
            }
        }
        crash?.let { text ->
            item {
                Column(Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x33FF6B6B)).padding(14.dp)) {
                    Text("التطبيق قفل فجأة آخر مرة", style = G.t(15, FontWeight.Bold))
                    Text("ابعت تفاصيل الخطأ علشان نصلّحه بسرعة.", style = G.t(12, color = G.text2))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("إرسال التفاصيل", style = G.t(13, FontWeight.Bold, G.accentInk, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(G.accent).clickable {
                                context.startActivity(android.content.Intent.createChooser(
                                    android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(android.content.Intent.EXTRA_TEXT, text), "إرسال تفاصيل الخطأ"))
                            }.padding(horizontal = 14.dp, vertical = 8.dp))
                        Text("تجاهل", style = G.t(13, FontWeight.SemiBold, G.text, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(G.surface2).clickable {
                                java.io.File(context.filesDir, "last_crash.txt").delete(); crash = null
                            }.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar("", "ع", 64.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text("أنت", style = G.t(24, FontWeight.Bold, line = 1.2f))
                    Text("من غير حساب جوجل · كل بياناتك على موبايلك", style = G.t(12, color = G.muted))
                }
            }
        }
        // a fresh install: show how to bring things over from the old app (it's also in the settings)
        if (Store.subscriptions.isEmpty() && Store.history.isEmpty()) item { Box(Modifier.padding(top = 8.dp)) { ImportCard() } }

        val unfinished = com.ali.mushahad.next.data.Resume.list().uniq()
        if (unfinished.isNotEmpty()) {
            item { Section("كمّل المشاهدة", 0) { AppState.libraryOpen.value = "resume" } }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(unfinished.take(20), key = { "r:" + it.url }) { v -> SmallCard(v) }
                }
            }
        }
        if (Store.history.isNotEmpty()) {
            item { Section("السجل", 0) { AppState.libraryOpen.value = "history" } }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(Store.history.toList().uniq().take(20), key = { "h:" + it.url }) { v -> SmallCard(v) }
                }
            }
        }
        item { Section("قوايم التشغيل", Store.playlists.size) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "new") {
                    Column(Modifier.width(120.dp).clip(RoundedCornerShape(12.dp)).clickable { AppState.newPlaylist.value = true }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(G.surface2), contentAlignment = Alignment.Center) {
                            Icon(Ic.of(Ic.PLUS), null, tint = G.accent, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("قايمة جديدة", style = G.t(13, FontWeight.SemiBold, G.accent))
                    }
                }
                items(Store.playlists.toList(), key = { "pl:" + it.id }) { p ->
                    PlaylistCard(p.name, "${p.items.size} فيديو", p.items.firstOrNull()?.thumb ?: "", p.items.size) {
                        openPlaylist(PlaylistRef(localId = p.id))
                    }
                }
            }
        }
        item { Section("المكتبة", 0) }
        item {
            LibraryRow(likedList.firstOrNull()?.thumb, Ic.LIKE, "فيديوهات أعجبتك", "${likedList.size} فيديو") {
                AppState.libraryOpen.value = "liked"
            }
        }
        item {
            LibraryRow(Store.saved.firstOrNull()?.thumb, Ic.SAVE, "المحفوظة", "${Store.saved.size} فيديو") {
                AppState.libraryOpen.value = "saved"
            }
        }
        item {
            val dls = com.ali.mushahad.next.data.Downloads.list
            val running = dls.count { it.state == "running" || it.state == "queued" }
            LibraryRow(
                dls.firstOrNull { it.state == "done" }?.let { it.vid.thumb }, Ic.DOWNLOAD, "التنزيلات",
                if (running > 0) "بيتنزّل $running دلوقتي" else "${dls.count { it.state == "done" }} فيديو تتفرج عليه من غير نت"
            ) { AppState.openDownloads() }
        }
    }
}

/** A video in one of the sideways rows of «أنت». */
@Composable
private fun SmallCard(v: Vid) {
    Column(Modifier.width(150.dp).clickable { openVideo(v) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) {
            Img(v.thumb, Modifier.fillMaxSize())
            WatchedBar(v.url)
        }
        Spacer(Modifier.height(6.dp))
        Text(v.title, style = G.t(12, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(v.channel, style = G.t(11, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** «نسخة احتياطية»: saves everything in one file, wherever you choose (the phone, Google Drive…). */
@Composable
private fun BackupCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    com.ali.mushahad.next.data.Backup.export(context, uri)
                    Toast.makeText(context, "اتحفظت النسخة الاحتياطية", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "معرفناش نحفظ النسخة: ${e.message}", Toast.LENGTH_LONG).show()
                }
                busy = false
            }
        }
    }
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(G.surface).padding(16.dp)) {
        Text("نسخة احتياطية", style = G.t(15, FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(
            "ملف واحد فيه اشتراكاتك وقوايمك وسجلك وإعجاباتك وإعداداتك (من غير الفيديوهات المتنزّلة). احفظه برّه الموبايل، زي جوجل درايف، علشان ترجّعه لو غيّرت الموبايل.",
            style = G.t(13, color = G.text2)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (busy) "بنحفظ…" else "احفظ نسخة",
            style = G.t(13, FontWeight.Bold, G.accentInk, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.accent)
                .clickable(enabled = !busy) {
                    try { picker.launch(com.ali.mushahad.next.data.Backup.fileName()) } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, "مفيش تطبيق ملفات على الجهاز ده", Toast.LENGTH_LONG).show()
                    }
                }
                .padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

/** «استرجاع أو استيراد»: a backup of this app, or subscriptions and history from the old app's backup file. */
@Composable
private fun ImportCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                try {
                    val r = Repo.importFile(context, uri)
                    Toast.makeText(context, "تم: ${r.subscriptions} قناة و ${r.history} فيديو من السجل" + if (r.playlists > 0) " و ${r.playlists} قايمة" else "", Toast.LENGTH_LONG).show()
                    AppState.homeLoaded.value = false
                } catch (e: Exception) {
                    Toast.makeText(context, "الملف ده مش مناسب: ${e.message}", Toast.LENGTH_LONG).show()
                }
                importing = false
            }
        }
    }
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(G.accentSoft).padding(16.dp)) {
        Text("استرجاع نسخة أو استيراد من القديم", style = G.t(15, FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(
            "اختار ملف نسخة احتياطية من التطبيق ده، وهتتضاف على اللي عندك من غير ما تمسح حاجة. أو من مُشاهَد القديم: الإعدادات ← النسخ الاحتياطي والاستعادة ← تصدير قاعدة البيانات. وبعدين اختار الملف هنا.",
            style = G.t(13, color = G.text2)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (importing) "بنستورد…" else "اختار الملف",
            style = G.t(13, FontWeight.Bold, G.accentInk, 1.2f),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(G.accent)
                .clickable(enabled = !importing) { picker.launch(arrayOf("application/zip", "application/json", "*/*")) }
                .padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

/** One line of «المكتبة»: a picture (or an icon), the name and a count, like YouTube's library rows. */
@Composable
private fun LibraryRow(thumb: String?, icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(G.surface2), contentAlignment = Alignment.Center) {
            if (!thumb.isNullOrBlank()) Img(thumb, Modifier.fillMaxSize())
            else Icon(Ic.of(icon), null, tint = G.text, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = G.t(15, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = G.t(12, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Ic.of(Ic.BACK), null, tint = G.muted, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
    }
}

/** A list from your library on its own page: «السجل», «فيديوهات أعجبتك» or «المحفوظة», with «تشغيل الكل». */
@Composable
fun LibraryListScreen(kind: String) {
    val (title, list) = when (kind) {
        "liked" -> "فيديوهات أعجبتك" to Store.likedVideos()
        "saved" -> "المحفوظة" to Store.saved.toList()
        "resume" -> "كمّل المشاهدة" to com.ali.mushahad.next.data.Resume.list()
        else -> "السجل" to Store.history.toList()
    }
    val vids = list.uniq()
    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        PageTopBar(title, "${vids.size} فيديو") { AppState.libraryOpen.value = null }
        if (vids.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    when (kind) { "liked" -> "لسه معجبتش بأي فيديو"; "saved" -> "مفيش فيديوهات محفوظة"; "resume" -> "مفيش فيديوهات واقف في نصها"; else -> "السجل فاضي" },
                    style = G.t(15, FontWeight.Medium, color = G.muted)
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "play") {
                    Text(
                        "▶  تشغيل الكل", style = G.t(14, FontWeight.Bold, G.accentInk, 1.2f),
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp).clip(RoundedCornerShape(18.dp)).background(G.accent)
                            .clickable { AppState.libraryOpen.value = null; playQueue(vids, 0, title) }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
                items(vids, key = { "lib:" + it.url }) { v -> RelatedRow(v) }
            }
        }
    }
}

/** «الإعدادات» on its own page (YouTube keeps them behind the ⚙ on «أنت»). */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        PageTopBar("الإعدادات") { AppState.settingsOpen.value = false }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Section("التشغيل", 0) }
            item { SettingSwitch("التشغيل في الخلفية", "الصوت يكمّل لما تقفل الشاشة أو تفتح تطبيق تاني، والتحكم من الإشعارات", Store.backgroundPlay.value) { Store.setBackgroundPlay(context, it) } }
            item { SettingSwitch("صورة جوه صورة", "لما تخرج من التطبيق والفيديو شغال، يفضل في شباك صغير فوق أي حاجة", Store.pip.value) { Store.setPip(context, it) } }
            item { SettingSwitch("يكمّل من مكان ما وقفت", "الفيديو اللي مخلّصتوش يبدأ من آخر ثانية شفتها (مش الأغاني)", com.ali.mushahad.next.data.Resume.on.value) { com.ali.mushahad.next.data.Resume.setOn(context, it) } }
            item { SettingSwitch("تشغيل تلقائي", "لما الفيديو يخلص، اللي بعده يشتغل لوحده", Store.autoplay.value) { Store.setAutoplay(context, it) } }
            item { SettingSwitch("المعاينة التلقائية على الواي فاي بس", "علشان متصرفش من باقة الموبايل", Store.previewOnWifiOnly.value) { Store.setPreviewOnWifiOnly(context, it) } }
            item { Section("اللغة", 0) }
            item { SettingSwitch("دبلجة عربية تلقائية", "لو الفيديو مش عربي وليه دبلجة عربية على يوتيوب، يشتغل بالعربي على طول", Store.autoDub.value) { Store.setAutoDub(context, it) } }
            item { SettingSwitch("ترجمة عربية لو مفيش دبلجة", "الفيديو اللي مش عربي ومالوش دبلجة تظهر عليه ترجمة عربية مكتوبة", Store.autoArSubs.value) { Store.setAutoArSubs(context, it) } }
            item { Section("الاقتراحات", 0) }
            item { SettingSwitch("إخفاء فيديوهات المزيكا", "الأغاني والكليبات متظهرش في الاقتراحات (إلا من القنوات اللي مشترك فيها)", Store.noMusic.value) { toggleHideMusic(context) } }
            item {
                var confirm by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable { confirm = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("امسح اللي التطبيق اتعلمه عني", style = G.t(14, FontWeight.SemiBold))
                        Text("الاقتراحات ترجع تبدأ من الأول (اشتراكاتك وسجلك مش هيتمسحوا)", style = G.t(12, color = G.muted))
                    }
                    if (confirm) {
                        Text("تأكيد", style = G.t(13, FontWeight.Bold, G.accentInk, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFFF8A8A)).clickable {
                                com.ali.mushahad.next.data.Taste.reset(); confirm = false
                                Toast.makeText(context, "اتمسح. الاقتراحات هتتعلّم من جديد", Toast.LENGTH_SHORT).show()
                            }.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            item { Section("بياناتك", 0) }
            item { BackupCard() }
            item { Spacer(Modifier.height(12.dp)) }
            item { ImportCard() }
        }
    }
}

/** A section title; with [onClick] it gets YouTube's little arrow and opens the full list. */
@Composable
private fun Section(title: String, count: Int, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = G.t(18, FontWeight.Bold, line = 1.2f))
        Spacer(Modifier.width(8.dp))
        if (count > 0) Text(fmtCount(count.toLong()), style = G.t(12, color = G.muted))
        if (onClick != null) Icon(Ic.of(Ic.BACK), null, tint = G.text, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
    }
}

// ------------------------------------------------------------------ ⋮ sheet

@Composable
fun ItemSheet() {
    val v = AppState.sheetFor.value ?: return
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable { AppState.sheetFor.value = null })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF21C2420))
                .swallowTouches().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp, start = 8.dp, end = 8.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.muted))
            Spacer(Modifier.height(8.dp))
            val rows = listOfNotNull(
                Triple(Ic.PLAY, "تشغيل") { openVideo(v) },
                Triple(Ic.SAVE, if (Store.isSaved(v.url)) "شيله من المحفوظة" else "حفظ") { Store.toggleSaved(v) },
                if (com.ali.mushahad.next.data.Resume.has(v.url)) Triple(Ic.CLOSE, "شيله من «كمّل المشاهدة»") { com.ali.mushahad.next.data.Resume.forget(v.url) } else null,
                Triple(Ic.PLAYLIST, "أضف لقايمة تشغيل") { AppState.addToPlaylist.value = v },
                Triple(Ic.DOWNLOAD, if (com.ali.mushahad.next.data.Downloads.doneFor(v.url) != null) "متنزّل ✓ (افتح التنزيلات)" else "تنزيل") {
                    if (com.ali.mushahad.next.data.Downloads.doneFor(v.url) != null) AppState.openDownloads() else AppState.downloadFor.value = v
                },
                Triple(Ic.SHARE, "مشاركة") {
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, v.url), "مشاركة"))
                },
                // both leave YouTube's «تراجع» card in the video's place on the home page
                Triple(Ic.NOT_INTERESTED, "مش مهتم بالفيديو ده") { hideFromHome(context, v, channel = false) },
                Triple(Ic.BLOCK, "مش عايز اقتراحات من القناة دي") { hideFromHome(context, v, channel = true) }
            )
            rows.forEach { (path, label, action) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { AppState.sheetFor.value = null; action() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ic.of(path, filled = path == Ic.PLAY), null, tint = G.text, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(label, style = G.t(14, color = G.text))
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = G.t(14, FontWeight.SemiBold))
            Text(sub, style = G.t(12, color = G.muted))
        }
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedThumbColor = G.accentInk, checkedTrackColor = G.accent))
    }
}
