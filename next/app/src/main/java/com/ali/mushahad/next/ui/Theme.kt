package com.ali.mushahad.next.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours and type measured from YouTube's own dark theme (Ali's screenshots). */
object G {
    val bg = Color(0xFF0F0F0F)
    val surface = Color(0xFF1F1F1F)      // cards
    val surface2 = Color(0xFF272727)     // chips, buttons, panels
    val line = Color(0x1AFFFFFF)
    val text = Color(0xFFF1F1F1)
    val text2 = Color(0xFFF1F1F1)
    val muted = Color(0xFFAAAAAA)
    val accent = Color(0xFFF1F1F1)       // YouTube's "on" state is white
    val accentInk = Color(0xFF0F0F0F)
    val accentSoft = Color(0x26FFFFFF)
    val blue = Color(0xFF3EA6FF)
    val red = Color(0xFFFF0033)          // seek bar, logo, badges
    val bar = Color(0xFF0F0F0F)
    val tabOn = Color(0xFF33201F)        // selected top tab (dark red tint)
    val tabOnLine = Color(0xFF4A2B2C)

    /** The phone's own font, like the YouTube app. */
    val font = FontFamily.Default

    fun t(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = text, line: Float = 1.45f) =
        TextStyle(fontFamily = font, fontSize = size.sp, fontWeight = weight, color = color, lineHeight = (size * line).sp)
}

@Composable
fun MushahadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = G.accent, onPrimary = G.accentInk, background = G.bg, surface = G.bg,
            onBackground = G.text, onSurface = G.text
        ),
        content = content
    )
}

/** Line icons drawn from the same paths as the approved design. */
object Ic {
    private val cache = HashMap<String, ImageVector>()

    fun of(path: String, filled: Boolean = false, stroke: Float = 1.9f): ImageVector =
        cache.getOrPut(path + filled + stroke) {
            ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
                .addPath(
                    pathData = PathParser().parsePathString(path).toNodes(),
                    fill = if (filled) SolidColor(Color.White) else null,
                    stroke = if (filled) null else SolidColor(Color.White),
                    strokeLineWidth = stroke,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                ).build()
        }

    const val HOME = "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z"
    const val SHORTS = "M8 2h8a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V5a3 3 0 0 1 3-3zM10 9v6l5-3z"
    const val SUBS = "M4 7h16v12H4zM7 4h10M10 10.5v5l4-2.5z"
    const val YOU = "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c1.5-4 4.5-6 8-6s6.5 2 8 6"
    const val SEARCH = "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4"
    const val BELL = "M6 16v-5a6 6 0 0 1 12 0v5l2 2H4zM10 21h4"
    const val LIKE = "M7 10v11H3V10zM7 10l4-8c1.7 0 3 1.3 3 3v4h5.5a2 2 0 0 1 2 2.3l-1.4 8A2 2 0 0 1 18.1 21H7"
    const val DISLIKE = "M17 14V3h4v11zM17 14l-4 8c-1.7 0-3-1.3-3-3v-4H4.5a2 2 0 0 1-2-2.3l1.4-8A2 2 0 0 1 5.9 3H17"
    const val COMMENT = "M4 5h16v11H9l-5 4z"
    const val SAVE = "M6 3h12v18l-6-4-6 4z"
    const val SHARE = "M14 5l7 7-7 7M21 12H9a6 6 0 0 0-6 6"
    const val DOWNLOAD = "M12 4v11M7 10l5 5 5-5M5 20h14"
    const val MUSIC = "M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM20 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z"
    const val REFRESH = "M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7"
    const val MUSIC_OFF = "M9 18V5l11-2v13M6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM3 3l18 18"
    const val HISTORY = "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 3"
    const val PLAYLIST = "M4 6h12M4 12h12M4 18h7M17 14v6l5-3z"
    const val HEADPHONES = "M3 18v-6a9 9 0 0 1 18 0v6M3 18a2 2 0 0 0 2 2h1v-6H3zM21 18a2 2 0 0 1-2 2h-1v-6h3z"
    const val POPUP = "M3 5h18v14H3zM12 12h7v5h-7z"
    const val MORE_H = "M5 12h.01M12 12h.01M19 12h.01"
    const val MORE_V = "M12 5v.01M12 12v.01M12 19v.01"
    const val CHEV_DOWN = "M6 9l6 6 6-6"
    const val CLOSE = "M6 6l12 12M18 6L6 18"
    const val BACK = "M9 6l6 6-6 6"
    const val HEART = "M12 20.5s-7.5-4.6-7.5-10.4A4.2 4.2 0 0 1 12 7.6a4.2 4.2 0 0 1 7.5 2.5c0 5.8-7.5 10.4-7.5 10.4z"
    const val MENU = "M4 6h16M4 12h16M4 18h10"
    const val MUTED = "M11 5L6 9H2v6h4l5 4zM23 9l-6 6M17 9l6 6"
    const val SOUND = "M11 5L6 9H2v6h4l5 4zM15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14"
    const val IMPORT = "M12 3v12M7 10l5 5 5-5M4 21h16"
    const val SETTINGS = "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM10.3 2.5h3.4l.5 2.6a7.5 7.5 0 0 1 1.9 1.1l2.5-.9 1.7 2.9-2 1.7a7.6 7.6 0 0 1 0 2.2l2 1.7-1.7 2.9-2.5-.9a7.5 7.5 0 0 1-1.9 1.1l-.5 2.6h-3.4l-.5-2.6a7.5 7.5 0 0 1-1.9-1.1l-2.5.9-1.7-2.9 2-1.7a7.6 7.6 0 0 1 0-2.2l-2-1.7 1.7-2.9 2.5.9a7.5 7.5 0 0 1 1.9-1.1z"
    const val NOT_INTERESTED = "M5 5l14 14M19 5L5 19"
    const val PLAY = "M7 4l13 8-13 8z"
    const val PAUSE = "M7 5h4v14H7zM13 5h4v14h-4z"
    const val FS = "M14 4h6v6M20 4l-6.5 6.5M10 20H4v-6M4 20l6.5-6.5"
    const val FS_EXIT = "M20 10h-6V4M14 10l6.5-6.5M4 14h6v6M10 14l-6.5 6.5"
    const val CC = "M3 6h18v12H3zM10 10.5a2 2 0 1 0 0 3M17 10.5a2 2 0 1 0 0 3"
    const val CHECK = "M5 12l5 5 9-10"
    const val SHUFFLE = "M3 7h4l10 10h4M3 17h4l3-3M14 10l3-3h4M18 4l3 3-3 3M18 14l3 3-3 3"
    const val EDIT = "M4 20h4L19 9l-4-4L4 16zM14 6l4 4"
    const val PLUS = "M12 5v14M5 12h14"
    const val NEXT = "M5 5l10 7-10 7zM17 5h2.5v14H17z"
    const val GAMING = "M7 8h10a5 5 0 0 1 5 5v1a3 3 0 0 1-5.5 1.7L15 14H9l-1.5 1.7A3 3 0 0 1 2 14v-1a5 5 0 0 1 5-5zM7 10.5v3M5.5 12h3M16 11h.01M18 13h.01"
    const val MOVIE = "M4 4h16v16H4zM4 9h16M8 4l2 5M13 4l2 5"
    const val BLOCK = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM5.6 5.6l12.8 12.8"
    const val PREV = "M19 5L9 12l10 7zM4.5 5H7v14H4.5z"
}
