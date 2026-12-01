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

@Composable
fun SearchScreen() {
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Repo.SearchResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun run(q: String) {
        if (q.isBlank()) return
        query = q
        loading = true
        scope.launch {
            result = try { Repo.search(q) } catch (_: Exception) { Repo.SearchResult(emptyList(), emptyList()) }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.BACK, "رجوع") { AppState.searchOpen.value = false }
            Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).background(G.surface2).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text("ابحث في مُشاهَد", style = G.t(14, color = G.muted))
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = G.t(14), cursorBrush = SolidColor(G.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { run(query) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            IconBtn(Ic.SEARCH, "بحث") { run(query) }
        }
        val r = result
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
            r == null -> {
                val recent = Store.history.take(8).map { it.title }
                LazyColumn(contentPadding = PaddingValues(horizontal = 6.dp)) {
                    items(recent) { t ->
                        Row(Modifier.fillMaxWidth().clickable { run(t) }.padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Ic.of(Ic.HISTORY), null, tint = G.muted, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(t, style = G.t(14), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(r.channels.uniq().take(3), key = { "c:" + it.url }) { ch -> ChannelResult(ch) }
                items(r.videos.uniq(), key = { "v:" + it.url }) { v -> RelatedRow(v) }
            }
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

// ------------------------------------------------------------------ Subscriptions

@Composable
fun SubscriptionsScreen() {
    var feed by remember { mutableStateOf<List<Vid>?>(null) }
    LaunchedEffect(Store.subscriptions.size) {
        feed = try { Repo.subscriptionsFeed() } catch (_: Exception) { emptyList() }
    }
    Column(Modifier.fillMaxSize()) {
        Text("الاشتراكات", style = G.t(20, FontWeight.Bold), modifier = Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(Store.subscriptions.toList().uniq(), key = { "ch:" + Store.channelKey(it.url) }) { ch ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(60.dp).clip(RoundedCornerShape(10.dp)).clickable { openChannel(ch) }) {
                    Avatar(ch.avatar, ch.name, 52.dp)
                    Spacer(Modifier.height(4.dp))
                    Text(ch.name, style = G.t(11, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val f = feed
        when {
            Store.subscriptions.isEmpty() -> Text(
                "لسه مش مشترك في قنوات. اشترك من صفحة أي فيديو، أو استورد اشتراكاتك من صفحة «أنت».",
                style = G.t(14, color = G.muted), modifier = Modifier.padding(20.dp)
            )
            f == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
            else -> LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(f.uniq().sortedByDescending { it.published }, key = { "f:" + it.url }) { v -> RelatedRow(v) }
            }
        }
    }
}

// ------------------------------------------------------------------ You

@Composable
fun YouScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                try {
                    val r = Repo.importFile(context, uri)
                    Toast.makeText(context, "تم: ${r.subscriptions} قناة و ${r.history} فيديو من السجل", Toast.LENGTH_LONG).show()
                    AppState.homeLoaded.value = false
                } catch (e: Exception) {
                    Toast.makeText(context, "الملف ده مش مناسب: ${e.message}", Toast.LENGTH_LONG).show()
                }
                importing = false
            }
        }
    }
    var crash by remember { mutableStateOf(java.io.File(context.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        crash?.let { text ->
            item {
                Column(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x33FF6B6B)).padding(14.dp)) {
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
            Row(Modifier.statusBarsPadding().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar("", "ع", 60.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("أنت", style = G.t(20, FontWeight.Bold))
                    Text("من غير حساب جوجل · كل بياناتك على موبايلك", style = G.t(12, color = G.muted))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(G.accentSoft).padding(16.dp)) {
                Text("استيراد من مُشاهَد القديم", style = G.t(15, FontWeight.Bold))
                Spacer(Modifier.height(4.dp))
                Text(
                    "في مُشاهَد القديم: الإعدادات ← النسخ الاحتياطي والاستعادة ← تصدير قاعدة البيانات. وبعدين اختار الملف هنا، وهيتنقل اشتراكاتك وسجلك.",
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
        item {
            val dls = com.ali.mushahad.next.data.Downloads.list
            val running = dls.count { it.state == "running" || it.state == "queued" }
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(G.surface)
                    .clickable { AppState.downloadsOpen.value = true }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ic.of(Ic.DOWNLOAD), null, tint = G.accent, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("التنزيلات", style = G.t(15, FontWeight.Bold))
                    Text(
                        if (running > 0) "بيتنزّل $running دلوقتي" else "${dls.count { it.state == "done" }} فيديو تتفرج عليه من غير نت",
                        style = G.t(12, color = G.muted)
                    )
                }
                Icon(Ic.of(Ic.BACK), null, tint = G.muted, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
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
        item { Section("السجل", Store.history.size) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(Store.history.toList().uniq().take(20), key = { "h:" + it.url }) { v ->
                    Column(Modifier.width(150.dp).clickable { openVideo(v) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) { Img(v.thumb, Modifier.fillMaxSize()) }
                        Spacer(Modifier.height(6.dp))
                        Text(v.title, style = G.t(12, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { Section("المحفوظة", Store.saved.size) }
        items(Store.saved.toList().uniq(), key = { "s:" + it.url }) { v -> Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { RelatedRow(v) } }
        item { Section("التشغيل", 0) }
        item { SettingSwitch("التشغيل في الخلفية", "الصوت يكمّل لما تقفل الشاشة أو تفتح تطبيق تاني، والتحكم من الإشعارات", Store.backgroundPlay.value) { Store.setBackgroundPlay(context, it) } }
        item { SettingSwitch("صورة جوه صورة", "لما تخرج من التطبيق والفيديو شغال، يفضل في شباك صغير فوق أي حاجة", Store.pip.value) { Store.setPip(context, it) } }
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
                            android.widget.Toast.makeText(context, "اتمسح. الاقتراحات هتتعلّم من جديد", android.widget.Toast.LENGTH_SHORT).show()
                        }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        item { SettingSwitch("دبلجة عربية تلقائية", "لو الفيديو مش عربي وليه دبلجة عربية على يوتيوب، يشتغل بالعربي على طول", Store.autoDub.value) { Store.setAutoDub(context, it) } }
        item { SettingSwitch("ترجمة عربية لو مفيش دبلجة", "الفيديو اللي مش عربي ومالوش دبلجة تظهر عليه ترجمة عربية مكتوبة", Store.autoArSubs.value) { Store.setAutoArSubs(context, it) } }
        item { SettingSwitch("تشغيل تلقائي", "لما الفيديو يخلص، اللي بعده يشتغل لوحده", Store.autoplay.value) { Store.setAutoplay(context, it) } }
        item {
            val previewWifi by Store.previewOnWifiOnly
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("المعاينة التلقائية على الواي فاي بس", style = G.t(14, FontWeight.SemiBold))
                    Text("علشان متصرفش من باقة الموبايل", style = G.t(12, color = G.muted))
                }
                Switch(
                    checked = previewWifi, onCheckedChange = { Store.setPreviewOnWifiOnly(context, it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = G.accentInk, checkedTrackColor = G.accent)
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = G.t(16, FontWeight.Bold))
        Spacer(Modifier.width(8.dp))
        if (count > 0) Text(fmtCount(count.toLong()), style = G.t(12, color = G.muted))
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
            val rows = listOf(
                Triple(Ic.PLAY, "تشغيل") { openVideo(v) },
                Triple(Ic.MUSIC_OFF, "تشغيل بدون موسيقى") { Store.setNoMusic(context, true); openVideo(v) },
                Triple(Ic.SAVE, if (Store.isSaved(v.url)) "شيله من المحفوظة" else "حفظ") { Store.toggleSaved(v) },
                Triple(Ic.PLAYLIST, "أضف لقايمة تشغيل") { AppState.addToPlaylist.value = v },
                Triple(Ic.DOWNLOAD, if (com.ali.mushahad.next.data.Downloads.doneFor(v.url) != null) "متنزّل ✓ (افتح التنزيلات)" else "تنزيل") {
                    if (com.ali.mushahad.next.data.Downloads.doneFor(v.url) != null) AppState.downloadsOpen.value = true else AppState.downloadFor.value = v
                },
                Triple(Ic.SHARE, "مشاركة") {
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, v.url), "مشاركة"))
                },
                Triple(Ic.NOT_INTERESTED, "مش مهتم بالفيديو ده") {
                    com.ali.mushahad.next.data.Taste.notInterested(v)
                    AppState.homeEntries.value = AppState.homeEntries.value.filterNot { it is com.ali.mushahad.next.data.FeedEntry.Video && it.vid.url == v.url }
                }
            )
            rows.forEach { (path, label, action) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { AppState.sheetFor.value = null; action() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hi = path == Ic.MUSIC_OFF
                    Icon(Ic.of(path, filled = path == Ic.PLAY), null, tint = if (hi) G.accent else G.text, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(label, style = G.t(14, color = if (hi) G.accent else G.text))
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
