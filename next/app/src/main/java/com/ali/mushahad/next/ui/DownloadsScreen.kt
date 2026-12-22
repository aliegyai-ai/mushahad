package com.ali.mushahad.next.ui

import android.Manifest
import android.os.Build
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.data.DownloadOption
import com.ali.mushahad.next.data.Downloads
import com.ali.mushahad.next.data.Repo
import com.ali.mushahad.next.data.Vid

fun fmtSize(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024L * 1024 -> "${bytes / 1024} كيلو"
    bytes < 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f", bytes / 1048576.0).removeSuffix(".0") + " ميجا"
    else -> String.format(java.util.Locale.US, "%.2f", bytes / 1073741824.0) + " جيجا"
}

/** Asks once for notification permission (Android 13+) so download progress shows. */
@Composable
private fun rememberAskNotifications(): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

// ------------------------------------------------------------------ «تنزيل» panel for one video

@Composable
fun DownloadPanel() {
    val vid = AppState.downloadFor.value ?: return
    val context = LocalContext.current
    val ask = rememberAskNotifications()
    var options by remember(vid.url) { mutableStateOf<List<DownloadOption>?>(null) }
    var failed by remember(vid.url) { mutableStateOf(false) }
    LaunchedEffect(vid.url) {
        try { options = Downloads.options(Repo.streamInfo(vid.url)) } catch (_: Exception) { failed = true }
    }
    val close = { AppState.downloadFor.value = null }
    SimplePanel(onClose = close) {
        Text("تنزيل", style = G.t(16, FontWeight.Bold), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        Text(vid.title, style = G.t(12, color = G.muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(6.dp))
        val existing = Downloads.list.filter { it.vid.url == vid.url }
        existing.forEach { d ->
            Text(
                "عندك نسخة ${d.label} " + when (d.state) { "done" -> "متنزّلة ✓"; "failed" -> "(فشلت)"; "paused" -> "(متوقفة)"; else -> "(بتتنزّل)" },
                style = G.t(12, color = G.accent), modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        when {
            failed -> Text("معرفناش نجيب الجودات. اتأكد من النت وجرّب تاني.", style = G.t(13, color = G.muted), modifier = Modifier.padding(16.dp))
            options == null -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = G.accent) }
            else -> options!!.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        ask()
                        Downloads.enqueue(context, vid, o.height)
                        close()
                    }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ic.of(if (o.height == 0) Ic.MUSIC else Ic.DOWNLOAD), null, tint = if (o.height == 720) G.accent else G.text, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (o.height == 0) "صوت بس" else "${o.height}p" + if (o.height >= 1080) "  HD" else "",
                        style = G.t(14, if (o.height == 720) FontWeight.Bold else FontWeight.Normal), modifier = Modifier.weight(1f)
                    )
                    Text(if (o.bytes > 0) "≈ " + fmtSize(o.bytes) else "", style = G.t(12, color = G.muted))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ «تنزيل الكل» for a playlist

@Composable
fun DownloadListPanel() {
    val req = AppState.downloadList.value ?: return
    val context = LocalContext.current
    val ask = rememberAskNotifications()
    val close = { AppState.downloadList.value = null }
    SimplePanel(onClose = close) {
        Text("تنزيل القايمة كلها", style = G.t(16, FontWeight.Bold), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        Text("${req.second.size} فيديو من «${req.first}»", style = G.t(12, color = G.muted), modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(6.dp))
        listOf(720 to "720p (مستحسن)", 360 to "360p (أصغر)", 0 to "صوت بس (أصغر بكتير)").forEach { (h, label) ->
            PanelRow(if (h == 0) Ic.MUSIC else Ic.DOWNLOAD, label) {
                ask()
                req.second.forEach { v -> Downloads.enqueue(context, v, h) }
                close()
                AppState.openDownloads()
            }
        }
    }
}

// ------------------------------------------------------------------ downloads page

@Composable
fun DownloadsScreen() {
    val context = LocalContext.current
    val items = Downloads.list.toList()
    Box(Modifier.fillMaxSize().background(G.bg).swallowTouches()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 100.dp), modifier = Modifier.fillMaxSize()) {
            item {
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Ic.BACK, "رجوع", G.text, 44.dp, 22.dp) { AppState.downloadsOpen.value = false }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text("التنزيلات", style = G.t(20, FontWeight.Bold))
                        val used = Downloads.usedBytes()
                        Text(
                            "${items.count { it.state == "done" }} متنزّل" + if (used > 0) " · ${fmtSize(used)}" else "",
                            style = G.t(12, color = G.muted)
                        )
                    }
                }
            }
            if (items.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Ic.of(Ic.DOWNLOAD), null, tint = G.muted, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("مفيش تنزيلات لسه", style = G.t(15, FontWeight.Bold))
                        Text("دوس «تنزيل» تحت أي فيديو، وتتفرج عليه بعدين من غير نت.", style = G.t(13, color = G.muted))
                    }
                }
            }
            items(items, key = { it.id }) { d ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = d.state == "done") { openVideo(d.vid, soundOnly = d.audioOnly) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(G.surface2)) {
                        Img(d.vid.thumb, Modifier.fillMaxSize())
                        if (d.audioOnly) {
                            Box(Modifier.align(Alignment.BottomStart).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xCC000000)).padding(3.dp)) {
                                Icon(Ic.of(Ic.MUSIC), null, tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }
                        DurationBadge(d.vid.duration, false)
                        WatchedBar(d.vid.url)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(d.vid.title, style = G.t(13, FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val status = when (d.state) {
                            "done" -> "${d.label} · ${fmtSize(d.total)}"
                            "running" -> "${d.label} · ${(d.progress * 100).toInt()}% · ${fmtSize(d.done)} من ${fmtSize(d.total)}"
                            "queued" -> "${d.label} · في الطابور"
                            "paused" -> "${d.label} · متوقف ${if (d.total > 0) "عند ${(d.progress * 100).toInt()}%" else ""}"
                            else -> "${d.label} · فشل، دوس ↻ وجرّب تاني"
                        }
                        Text(status, style = G.t(11, color = if (d.state == "failed") Color(0xFFFF8A8A) else G.muted), maxLines = 2)
                        if (d.state == "running" || d.state == "paused" || d.state == "queued") {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { d.progress }, color = G.red, trackColor = G.surface2,
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    when (d.state) {
                        "running", "queued" -> IconBtn(Ic.PAUSE, "إيقاف مؤقت", G.text, 38.dp, 18.dp) { Downloads.pause(d.id) }
                        "paused", "failed" -> IconBtn(Ic.REFRESH, "كمّل", G.accent, 38.dp, 20.dp) { Downloads.resume(context, d.id) }
                    }
                    IconBtn(Ic.CLOSE, "مسح", G.muted, 38.dp, 18.dp) { Downloads.delete(d.id) }
                }
            }
        }
    }
}
