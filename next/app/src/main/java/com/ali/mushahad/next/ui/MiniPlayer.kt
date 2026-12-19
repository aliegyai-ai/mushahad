package com.ali.mushahad.next.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ali.mushahad.next.player.Players
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which corner the floating player sits in; kept between openings. */
private var lastCorner = 0 // 0 top-left (YouTube's spot), 1 top-right, 2 bottom-left, 3 bottom-right

/**
 * Floating mini player: drag it anywhere, let go and it glides to the nearest corner,
 * fling it off the side to close, tap it to open the video again.
 */
@Composable
fun FloatingMiniPlayer() {
    Players.nowPlaying.value ?: return
    val context = LocalContext.current
    val player = remember { Players.main(context) }
    val playing = rememberIsPlaying(player)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var progress by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(player) {
        while (true) {
            val d = player.duration
            progress = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }

    // AbsoluteAlignment: in Arabic (RTL) a plain TopStart is the top-RIGHT corner, which pushed the card off-screen
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.AbsoluteAlignment.TopLeft) {
        val w = 208.dp
        val h = w * 9f / 16f
        val margin = 12.dp
        val top = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.toPx() }
        val bottom = WindowInsets.navigationBars.getBottom(density) + with(density) { (62.dp + 12.dp).toPx() } // above the tab bar
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val mPx = with(density) { margin.toPx() }
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        fun corner(i: Int) = Offset(
            if (i % 2 == 0) mPx else maxW - wPx - mPx,
            if (i < 2) top else maxH - hPx - bottom
        )

        val pos = remember(maxW, maxH) { Animatable(corner(lastCorner), Offset.VectorConverter) }
        val alpha = remember { Animatable(0f) }
        val scale = remember { Animatable(0.85f) }
        LaunchedEffect(Unit) {
            launch { alpha.animateTo(1f, tween(180)) }
            scale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
        }

        Box(
            Modifier
                .absoluteOffset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                .width(w).height(h)
                .graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = scale.value; scaleY = scale.value
                }
                .shadow(14.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .pointerInput(maxW, maxH) {
                    val tracker = VelocityTracker()
                    detectDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onDrag = { change, drag ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, pos.value + change.position)
                            scope.launch { pos.snapTo(pos.value + drag) }
                        },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            val p = pos.value
                            val cx = p.x + wPx / 2
                            // thrown off the side (or more than half outside): close it
                            val offSide = cx < 0 || cx > maxW || (abs(v.x) > 2500 && abs(v.x) > abs(v.y) &&
                                ((v.x < 0 && p.x < mPx * 2) || (v.x > 0 && p.x > maxW - wPx - mPx * 2)))
                            if (offSide && !closing) {
                                closing = true
                                scope.launch {
                                    val out = Offset(if (cx < maxW / 2) -wPx * 1.3f else maxW + wPx * 0.3f, p.y)
                                    launch { alpha.animateTo(0f, tween(200)) }
                                    pos.animateTo(out, tween(220))
                                    Players.stopMain()
                                }
                                return@detectDragGestures
                            }
                            // otherwise glide to the corner it's heading for
                            val aimX = p.x + v.x * 0.12f + wPx / 2
                            val aimY = p.y + v.y * 0.12f + hPx / 2
                            val c = (if (aimX < maxW / 2) 0 else 1) + (if (aimY < maxH / 2) 0 else 2)
                            lastCorner = c
                            scope.launch {
                                pos.animateTo(corner(c), spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), v.let { Offset(it.x, it.y) })
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { AppState.watchOpen.value = true })
                }
        ) { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Box(Modifier.fillMaxSize()) {
            PlayerSurface(player, Modifier.fillMaxSize(), texture = true)
            // close
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(28.dp).clip(CircleShape)
                    .background(Color(0x99000000)).clickable { Players.stopMain() },
                contentAlignment = Alignment.Center
            ) { Icon(Ic.of(Ic.CLOSE), "إغلاق", tint = Color.White, modifier = Modifier.size(16.dp)) }
            // play / pause
            Box(
                Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape)
                    .background(Color(0x80000000)).clickable { if (player.isPlaying) player.pause() else player.play() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Ic.of(if (playing) Ic.PAUSE else Ic.PLAY, filled = true), if (playing) "إيقاف مؤقت" else "تشغيل", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            // progress line
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(G.red))
        } } }
    }
}
