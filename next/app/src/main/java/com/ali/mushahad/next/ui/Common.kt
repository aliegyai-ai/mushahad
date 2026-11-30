package com.ali.mushahad.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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

@Composable
fun Img(url: String, modifier: Modifier = Modifier) {
    AsyncImage(model = url.ifBlank { null }, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.background(G.surface2))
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
fun BoxScope.DurationBadge(seconds: Long, live: Boolean) {
    val label = if (live) "مباشر" else if (seconds > 0) fmtDuration(seconds) else return
    Text(
        label,
        style = G.t(12, FontWeight.SemiBold, Color.White, 1.2f),
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            .background(if (live) Color(0xE6B3123A) else Color(0xB8000000), RoundedCornerShape(7.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

fun fmtDuration(s: Long): String {
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

private val ar = Locale.forLanguageTag("ar-EG")

fun fmtCount(n: Long): String = when {
    n < 0 -> ""
    n < 1_000 -> String.format(ar, "%d", n)
    n < 1_000_000 -> String.format(ar, if (n < 10_000) "%.1f ألف" else "%.0f ألف", n / 1000.0).replace(".0 ", " ")
    else -> String.format(ar, "%.1f مليون", n / 1_000_000.0).replace(".0 ", " ")
}

fun fmtViews(n: Long): String = if (n < 0) "" else fmtCount(n) + " مشاهدة"

fun metaLine(views: Long, whenText: String): String =
    listOf(fmtViews(views), whenText).filter { it.isNotBlank() }.joinToString(" · ")
