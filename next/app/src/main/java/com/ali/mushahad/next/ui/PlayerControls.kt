package com.ali.mushahad.next.ui

import com.ali.mushahad.next.data.Store
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.ali.mushahad.next.player.Players
import kotlinx.coroutines.delay

/**
 * YouTube-style controls drawn over the video:
 * tap = show/hide, double-tap left/right = ∓10 s, swipe down = minimise (or leave full screen),
 * seek bar, full-screen button, and a ⚙ menu for quality, speed and captions.
 */
@Composable
fun PlayerControls(player: ExoPlayer, landscape: Boolean, onMinimize: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(true) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var buffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var duration by remember { mutableLongStateOf(player.duration.coerceAtLeast(0)) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var seekFlash by remember { mutableIntStateOf(0) } // -1 rewind, +1 forward
    var seekTotal by remember { mutableIntStateOf(0) }
    var flashKey by remember { mutableIntStateOf(0) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val menu = AppState.playerMenu.value

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                duration = player.duration.coerceAtLeast(0)
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // position ticker
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            delay(250)
        }
    }
    // auto-hide after 3 s while playing
    LaunchedEffect(visible, lastTouch, playing, menu) {
        if (visible && playing && !menu && scrubbing == null) {
            delay(3000)
            visible = false
        }
    }
    LaunchedEffect(flashKey) {
        if (flashKey > 0) { delay(700); seekFlash = 0; seekTotal = 0 }
    }

    val density = LocalDensity.current
    // the video is laid out left-to-right like on YouTube in every language
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier
                .graphicsLayer { translationY = dragY.coerceAtLeast(0f) * 0.6f }
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = {
                            visible = !visible
                            lastTouch = System.currentTimeMillis()
                        },
                        onDoubleTap = { o ->
                            val forward = o.x > size.width / 2
                            val step = if (forward) 10_000L else -10_000L
                            player.seekTo((player.currentPosition + step).coerceIn(0, player.duration.coerceAtLeast(0)))
                            seekFlash = if (forward) 1 else -1
                            seekTotal += 10
                            flashKey++
                        }
                    )
                }
                .pointerInput(landscape) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragY > with(density) { 90.dp.toPx() }) {
                                if (landscape) setFullScreen(context, false) else onMinimize()
                            }
                            dragY = 0f
                        },
                        onDragCancel = { dragY = 0f },
                        onVerticalDrag = { _, d -> dragY += d }
                    )
                }
        ) {
            // double-tap feedback: a soft half-circle with «10 ثواني»
            if (seekFlash != 0) {
                Box(
                    Modifier.fillMaxHeight().width(maxWidth * 0.4f)
                        .align(if (seekFlash > 0) Alignment.CenterEnd else Alignment.CenterStart)
                        .clip(if (seekFlash > 0) RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50) else RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50))
                        .background(Color(0x33FFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (seekFlash > 0) "▶▶" else "◀◀", style = G.t(18, FontWeight.Bold, Color.White, 1.1f))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text("$seekTotal ثانية", style = G.t(13, FontWeight.SemiBold, Color.White, 1.2f))
                        }
                    }
                }
            }

            if (buffering && !visible) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(42.dp))
            }

            AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                    // top: settings + captions on the left, minimise on the right (like YouTube in Arabic)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn(Ic.SETTINGS, "الإعدادات", Color.White, 46.dp, 26.dp) { AppState.playerMenu.value = true; lastTouch = System.currentTimeMillis() }
                        Box {
                            IconBtn(Ic.CC, "الترجمة", Color.White, 46.dp, 26.dp, filled = Players.chosenCaption.value != null) {
                                AppState.playerMenu.value = true; lastTouch = System.currentTimeMillis()
                            }
                        }
                        // YouTube's autoplay switch, next to the captions button
                        AutoplaySwitch(Store.autoplay.value) {
                            val on = !Store.autoplay.value
                            Store.setAutoplay(context, on)
                            android.widget.Toast.makeText(context, if (on) "التشغيل التلقائي مفعّل" else "التشغيل التلقائي متوقف", android.widget.Toast.LENGTH_SHORT).show()
                            lastTouch = System.currentTimeMillis()
                        }
                        val dub = Players.audioLabel()
                        if (dub != null) {
                            Text(if (dub == "عربي") "مدبلج" else dub, style = G.t(12, FontWeight.Bold, Color.White, 1.1f),
                                modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x66000000)).padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        IconBtn(Ic.CHEV_DOWN, "تصغير", Color.White, 46.dp, 26.dp) {
                            if (landscape) setFullScreen(context, false) else onMinimize()
                        }
                    }
                    // center: previous · play / pause · next, each in a soft dark circle
                    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                        val hasPrev = Players.hasPrevious()
                        val hasNext = Players.hasNext()
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0x40000000)), contentAlignment = Alignment.Center) {
                            IconBtn(Ic.PREV, "السابق", if (hasPrev) Color.White else Color(0x66FFFFFF), 52.dp, 26.dp, filled = true) {
                                if (hasPrev) Players.playPrevious() else player.seekTo(0)
                                lastTouch = System.currentTimeMillis()
                            }
                        }
                        Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                            if (buffering) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(50.dp))
                            } else {
                                Box(
                                    Modifier.size(68.dp).clip(CircleShape).background(Color(0x40000000))
                                        .clickable {
                                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                                            // it failed, or never got here: load it again
                                            if (Players.loadedUrl == null || Players.mainError.value != null) Players.retry()
                                            else if (player.isPlaying) player.pause() else { player.prepare(); player.play() }
                                            lastTouch = System.currentTimeMillis()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Ic.of(if (playing) Ic.PAUSE else Ic.PLAY, filled = true), if (playing) "إيقاف مؤقت" else "تشغيل", tint = Color.White, modifier = Modifier.size(38.dp))
                                }
                            }
                        }
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0x40000000)), contentAlignment = Alignment.Center) {
                            IconBtn(Ic.NEXT, "التالي", if (hasNext) Color.White else Color(0x66FFFFFF), 52.dp, 26.dp, filled = true) {
                                if (hasNext) { Players.playNext(); lastTouch = System.currentTimeMillis() }
                            }
                        }
                    }
                    // bottom: time pill, chapter pill, full screen
                    val chapters = Players.chapters()
                    val shown = scrubbing?.let { (it * duration).toLong() } ?: position
                    Row(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = if (landscape) 44.dp else 22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${fmtDuration(shown / 1000)} / ${fmtDuration(duration / 1000)}", style = G.t(14, FontWeight.Medium, Color.White, 1.2f),
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x66000000)).padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                        val chapter = chapters.lastOrNull { it.first <= shown }?.second
                        if (!chapter.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Row(
                                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(16.dp)).background(Color(0x66000000))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(chapter, style = G.t(14, FontWeight.Medium, Color.White, 1.2f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Text("  ›", style = G.t(16, FontWeight.Medium, Color.White, 1.1f))
                                }
                            }
                        }
                        Spacer(Modifier.weight(0.01f))
                        if (Players.speed.value != 1f) {
                            Text(speedLabel(Players.speed.value), style = G.t(12, FontWeight.Bold, Color.White, 1.2f),
                                modifier = Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x66000000)).padding(horizontal = 6.dp, vertical = 3.dp))
                        }
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0x40000000)), contentAlignment = Alignment.Center) {
                            IconBtn(if (landscape) Ic.FS_EXIT else Ic.FS, if (landscape) "خروج من ملء الشاشة" else "ملء الشاشة", Color.White, 44.dp, 24.dp) {
                                setFullScreen(context, !landscape)
                            }
                        }
                    }
                }
            }

            // thin seek line on the very bottom edge — always there, with a dot while controls show
            SeekLine(
                player = player, position = position, duration = duration, chapters = Players.chapters().map { it.first },
                scrubbing = scrubbing, showThumb = visible, landscape = landscape,
                onScrub = { scrubbing = it; visible = true; lastTouch = System.currentTimeMillis() },
                onDone = { scrubbing?.let { player.seekTo((it * duration).toLong()) }; scrubbing = null },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/** YouTube's seek bar: a hairline at the player's bottom edge, red for watched, grey for loaded, gaps between chapters. */
@Composable
private fun SeekLine(
    player: ExoPlayer, position: Long, duration: Long, chapters: List<Long>, scrubbing: Float?, showThumb: Boolean, landscape: Boolean,
    onScrub: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier
) {
    val frac = scrubbing ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val buffered = if (duration > 0) (player.bufferedPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val active = scrubbing != null
    Box(
        modifier.fillMaxWidth().height(40.dp).padding(horizontal = if (landscape) 16.dp else 0.dp)
            .padding(bottom = if (landscape) 16.dp else 0.dp)
            // one handler for press + drag: the finger owns the bar at once, nothing else steals it
            .pointerInput(duration) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (duration <= 0) return@awaitEachGesture
                    down.consume()
                    val r = 9.dp.toPx()
                    fun at(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    onScrub(at(down.position.x))
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) { ch.consume(); break }
                        ch.consume()
                        onScrub(at(ch.position.x))
                    }
                    onDone()
                }
            }
            .drawBehind {
                val h = (if (active) 4.dp else 3.dp).toPx()
                val r = (if (active) 9.dp else 7.dp).toPx()
                val y = size.height - 7.dp.toPx() - h / 2      // centre of the line
                val w = size.width
                val pad = 9.dp.toPx()
                val span = w - 2 * pad
                val gap = 2.dp.toPx()
                val cuts = chapters.filter { it > 0 && duration > 0 }.map { pad + it.toFloat() / duration * span }
                fun bar(from: Float, to: Float, color: Color) {
                    if (to <= from) return
                    var start = from
                    for (c in cuts) {
                        if (c <= start || c >= to) continue
                        drawRect(color, androidx.compose.ui.geometry.Offset(start, y - h / 2), androidx.compose.ui.geometry.Size((c - gap / 2 - start).coerceAtLeast(0f), h))
                        start = c + gap / 2
                    }
                    drawRect(color, androidx.compose.ui.geometry.Offset(start, y - h / 2), androidx.compose.ui.geometry.Size((to - start).coerceAtLeast(0f), h))
                }
                bar(0f, w, Color(0x66FFFFFF))
                bar(0f, pad + buffered * span, Color(0x99FFFFFF))
                bar(0f, pad + frac * span, G.red)
                if (showThumb || active) drawCircle(G.red, radius = r, center = androidx.compose.ui.geometry.Offset(pad + frac * span, y))
            }
    )
}

private fun capLabel(c: Players.Caption) = if (c.translated) c.label else c.label + if (c.auto) " (تلقائية)" else ""

private fun speedLabel(s: Float) = (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "×"

/** Quality / speed / captions panel, drawn on top of the whole app (see MushahadApp). */
@Composable
fun PlayerSettingsPanel() {
    if (!AppState.playerMenu.value) return
    val onClose = { AppState.playerMenu.value = false }
    var page by remember { mutableStateOf("main") }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0x80000000)).clickable { onClose() })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 460.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color(0xF71C2420))
                .swallowTouches().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(G.muted))
            Spacer(Modifier.height(6.dp))
            when (page) {
                "main" -> {
                    val q = Players.chosenQuality.value
                    SheetRow(Ic.SETTINGS, "الجودة", if (q == null) "تلقائي" else "${q}p") { page = "quality" }
                    SheetRow(Ic.PLAY, "السرعة", if (Players.speed.value == 1f) "عادي" else speedLabel(Players.speed.value)) { page = "speed" }
                    if (Players.audioTracks().size > 1) {
                        val orig = Players.audioTracks().firstOrNull { it.original }?.label ?: "الأصلي"
                        SheetRow(Ic.SOUND, "المقطع الصوتي", Players.audioLabel()?.let { "$it: مدبلج" } ?: "$orig: أصلي") { page = "audio" }
                    }
                    val c = Players.chosenCaption.value
                    SheetRow(Ic.CC, "الترجمة", c?.let { capLabel(it) } ?: "مقفولة") { page = "cc" }
                    val ctx = LocalContext.current
                    SheetRow(Ic.NEXT, "التشغيل التلقائي", if (Store.autoplay.value) "مفعّل" else "متوقف") { Store.setAutoplay(ctx, !Store.autoplay.value) }
                }
                "quality" -> {
                    SheetTitle("الجودة")
                    Option("تلقائي (مستحسن)", Players.chosenQuality.value == null) { Players.setQuality(null); onClose() }
                    val list = Players.qualities()
                    list.forEach { h -> Option("${h}p" + if (h >= 1080) "  HD" else "", Players.chosenQuality.value == h) { Players.setQuality(h); onClose() } }
                    if (list.isEmpty()) Text("مفيش جودات تانية للفيديو ده", style = G.t(13, color = G.muted), modifier = Modifier.padding(20.dp))
                }
                "speed" -> {
                    SheetTitle("السرعة")
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                        Option(if (s == 1f) "عادي" else speedLabel(s), Players.speed.value == s) { Players.setSpeed(s); onClose() }
                    }
                }
                "audio" -> {
                    SheetTitle("المقطع الصوتي")
                    Players.audioTracks().forEach { t ->
                        val label = when {
                            t.original -> "الأصلي (${t.label})"
                            t.arabic -> "عربي مدبلج"
                            else -> t.label + " (مدبلج)"
                        }
                        val selected = if (t.original) Players.chosenAudio.value == null else Players.chosenAudio.value == t.id
                        Option(label, selected) { Players.setAudio(t.id); onClose() }
                    }
                }
                "cc" -> {
                    SheetTitle("الترجمة")
                    Option("مقفولة", Players.chosenCaption.value == null) { Players.setCaption(null); onClose() }
                    val list = Players.captions()
                    list.forEach { c ->
                        Option(capLabel(c), Players.chosenCaption.value == c) { Players.setCaption(c); onClose() }
                    }
                    if (list.isEmpty()) Text("الفيديو ده مفيهوش ترجمة", style = G.t(13, color = G.muted), modifier = Modifier.padding(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(t: String) {
    Text(t, style = G.t(16, FontWeight.Bold), modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}

@Composable
private fun SheetRow(icon: String, title: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.of(icon), null, tint = G.text, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, style = G.t(15, FontWeight.SemiBold), modifier = Modifier.weight(1f))
        Text(value, style = G.t(13, color = G.muted))
    }
}

@Composable
private fun Option(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Ic.of(Ic.CHECK), null, tint = G.accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(label, style = G.t(15, if (selected) FontWeight.Bold else FontWeight.Normal, if (selected) G.accent else G.text))
    }
}

/** Full screen = landscape; leaving it goes back to portrait and then follows the phone again. */
fun setFullScreen(context: Context, on: Boolean) {
    val activity = context.findActivity() ?: return
    activity.requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
}

/** Hides the clock and navigation bars (a swipe from the edge shows them for a moment). */
fun hideSystemBars(context: Context, hide: Boolean) {
    val window = context.findActivity()?.window ?: return
    val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
    bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    val all = androidx.core.view.WindowInsetsCompat.Type.systemBars()
    if (hide) bars.hide(all) else bars.show(all)
}

/** Call when leaving the watch page so the app rotates freely again. */
fun releaseOrientation(context: Context) {
    context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** YouTube's autoplay switch on the player: a little track with a round knob (▶ on, ❚❚ off). */
@Composable
private fun AutoplaySwitch(on: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier.width(54.dp).height(46.dp).clip(RoundedCornerShape(23.dp))
            .clickable(onClickLabel = if (on) "إيقاف التشغيل التلقائي" else "تشغيل تلقائي", onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(36.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(if (on) Color(0xB3FFFFFF) else Color(0x66FFFFFF)))
        // absoluteOffset: «on» always sits on the right, whatever the language
        Box(
            Modifier.absoluteOffset(x = if (on) 9.dp else (-9).dp).size(22.dp).clip(CircleShape)
                .background(if (on) Color.White else Color(0xFF717171)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Ic.of(if (on) Ic.PLAY else Ic.PAUSE, filled = true), null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(11.dp))
        }
    }
}
