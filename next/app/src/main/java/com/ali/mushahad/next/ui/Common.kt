package com.ali.mushahad.next.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.util.Locale

private val ytThumb = Regex("""i\.ytimg\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/""")

/**
 * YouTube thumbnails often arrive small (480×360 with black bars). For a video picture we ask for the
 * sharp 1280×720 one first, then fall back step by step; for a Short ([tall]) the 720×1280 upright one.
 */
fun thumbCandidates(url: String, tall: Boolean = false, hd: Boolean = true): List<String> {
    if (url.isBlank()) return emptyList()
    val id = ytThumb.find(url)?.groupValues?.get(1) ?: return listOf(url)
    if (!hd) return listOf(url)
    val base = "https://i.ytimg.com/vi/$id/"
    val list = if (tall) listOf(base + "oar2.jpg", base + "hq720.jpg", base + "maxresdefault.jpg")
        else listOf(base + "hq720.jpg", base + "maxresdefault.jpg", base + "sddefault.jpg")
    return (list + url).distinct()
}

@Composable
fun Img(url: String, modifier: Modifier = Modifier, tall: Boolean = false, hd: Boolean = true) {
    val options = androidx.compose.runtime.remember(url, tall, hd) { thumbCandidates(url, tall, hd) }
    var i by androidx.compose.runtime.remember(options) { androidx.compose.runtime.mutableIntStateOf(0) }
    AsyncImage(
        model = options.getOrNull(i), contentDescription = null, contentScale = ContentScale.Crop,
        onError = { if (i < options.size - 1) i++ },
        modifier = modifier.background(G.surface2)
    )
}

@Composable
fun Avatar(url: String, name: String, size: Dp = 34.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(G.surface2), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1), style = G.t((size.value * 0.42f).toInt(), FontWeight.Bold, G.text2))
        if (url.isNotBlank()) Img(url, Modifier.matchParentSize())
    }
}

@Composable
fun IconBtn(path: String, desc: String, tint: Color = G.text, size: Dp = 42.dp, iconSize: Dp = 21.dp, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClickLabel = desc, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Ic.of(path, filled), contentDescription = desc, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun BoxScope.DurationBadge(seconds: Long, live: Boolean, music: Boolean = false) {
    val label = if (live) "مباشر" else if (seconds > 0) fmtDuration(seconds) + (if (music) " ♪" else "") else return
    Text(
        label,
        style = G.t(13, FontWeight.Medium, Color.White, 1.2f),
        modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomLeft).padding(8.dp)
            .background(if (live) G.red else Color(0x99000000), RoundedCornerShape(12.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

/** The red line at the bottom of a video's picture: how far you got in it. */
@Composable
fun BoxScope.WatchedBar(url: String) {
    val f = com.ali.mushahad.next.data.Resume.fraction(url)
    if (f <= 0f) return
    Box(
        Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomLeft).fillMaxWidth().height(4.dp).background(Color(0x99808080)),
        contentAlignment = androidx.compose.ui.AbsoluteAlignment.CenterLeft
    ) { Box(Modifier.fillMaxWidth(f).height(4.dp).background(G.red)) }
}

fun fmtDuration(s: Long): String {
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

// One digit style everywhere (Western digits, like YouTube in Egypt): no more "١٦٧" next to "2026".
private val num = Locale.US

fun fmtCount(n: Long): String = when {
    n < 0 -> ""
    n < 1_000 -> n.toString()
    n < 1_000_000 -> (if (n < 10_000) String.format(num, "%.1f", n / 1000.0) else (n / 1000).toString()).removeSuffix(".0") + " ألف"
    n < 1_000_000_000 -> String.format(num, "%.1f", n / 1_000_000.0).removeSuffix(".0") + " مليون"
    else -> String.format(num, "%.1f", n / 1_000_000_000.0).removeSuffix(".0") + " مليار"
}

/** Lists must never show the same link twice (a repeated key crashes the screen). */
fun List<com.ali.mushahad.next.data.Vid>.uniq() = filter { it.url.isNotBlank() }.distinctBy { it.url }

@JvmName("uniqChannels")
fun List<com.ali.mushahad.next.data.Channel>.uniq() = com.ali.mushahad.next.data.Store.dedupeChannels(this)

fun fmtViews(n: Long): String = if (n < 0) "" else fmtCount(n) + " مشاهدة"

/** «9 معجبين», «41 معجبًا», «19 ألف معجب» — the like count the way YouTube writes it under the title. */
fun fmtLikes(n: Long): String = when {
    n <= 0L -> ""
    n == 1L -> "معجب واحد"
    n in 2..10 -> "$n معجبين"
    n in 11..999 -> "$n معجبًا"
    else -> fmtCount(n) + " معجب"
}

fun metaLine(views: Long, published: Long, whenText: String): String =
    listOf(fmtViews(views), fmtWhen(published, whenText)).filter { it.isNotBlank() }.joinToString(" · ")

fun metaLine(v: com.ali.mushahad.next.data.Vid): String = metaLine(v.views, v.published, v.whenText)

/** Arabic counted noun: 1 → ساعة, 2 → ساعتين, 3‑10 → 3 ساعات, 11+ → 11 ساعة. */
private class AgeUnit(val one: String, val two: String, val few: String, val many: String)

private val MIN = AgeUnit("دقيقة", "دقيقتين", "دقائق", "دقيقة")
private val HOUR = AgeUnit("ساعة", "ساعتين", "ساعات", "ساعة")
private val DAY = AgeUnit("يوم", "يومين", "أيام", "يوم")
private val WEEK = AgeUnit("أسبوع", "أسبوعين", "أسابيع", "أسبوع")
private val MONTH = AgeUnit("شهر", "شهرين", "شهور", "شهر")
private val YEAR = AgeUnit("سنة", "سنتين", "سنين", "سنة")

private fun ago(n: Long, u: AgeUnit): String = "منذ " + when {
    n <= 1 -> u.one
    n == 2L -> u.two
    n in 3..10 -> "$n ${u.few}"
    else -> "$n ${u.many}"
}

private fun agoFromMillis(ms: Long): String {
    val d = (System.currentTimeMillis() - ms).coerceAtLeast(0) / 1000
    return when {
        d < 60 -> "الآن"
        d < 3600 -> ago(d / 60, MIN)
        d < 86_400 -> ago(d / 3600, HOUR)
        d < 7 * 86_400 -> ago(d / 86_400, DAY)
        d < 30 * 86_400 -> ago(d / (7 * 86_400), WEEK)
        d < 365 * 86_400 -> ago(d / (30 * 86_400), MONTH)
        else -> ago(d / (365 * 86_400), YEAR)
    }
}

private val englishAgo = Regex("""(\d+)\s*(second|sec|minute|min|hour|hr|day|week|wk|month|mo|year|yr)s?\.?\s+ago""", RegexOption.IGNORE_CASE)
private val isoDate = Regex("""^\d{4}-\d{2}-\d{2}T""")

/** "منذ 17 ساعة" from the upload time; falls back to translating YouTube's English text. */
fun fmtWhen(published: Long, text: String): String {
    if (published > 0) return agoFromMillis(published)
    val t = text.trim()
    if (t.isEmpty()) return ""
    if (isoDate.containsMatchIn(t)) {
        return try { agoFromMillis(java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli()) } catch (_: Exception) { "" }
    }
    englishAgo.find(t)?.let { m ->
        val n = m.groupValues[1].toLong()
        val u = when (m.groupValues[2].lowercase()) {
            "second", "sec" -> return "الآن"
            "minute", "min" -> MIN
            "hour", "hr" -> HOUR
            "day" -> DAY
            "week", "wk" -> WEEK
            "month", "mo" -> MONTH
            else -> YEAR
        }
        val prefix = if (t.startsWith("streamed", true)) "بث " else ""
        return prefix + ago(n, u)
    }
    return t
}
