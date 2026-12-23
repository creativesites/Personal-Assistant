package app.zuri.android.core.ui.town

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.TownColors
import app.zuri.android.core.ui.theme.Zuri

/** A 0→1 value looping over [baseMs] × the motion setting; frozen at [rest] when animations are off. */
@Composable
fun loop(baseMs: Int, pingPong: Boolean = false, rest: Float = 0f, label: String = "loop"): State<Float> {
    val motion = Zuri.motion
    if (motion.reduced) return remember { mutableFloatStateOf(rest) }
    val t = rememberInfiniteTransition(label)
    return t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(motion.ms(baseMs), easing = LinearEasing), if (pingPong) RepeatMode.Reverse else RepeatMode.Restart),
        label = label,
    )
}

/**
 * The town behind every screen: the sky (sun and drifting clouds by day, moon and fireflies at
 * dusk) and two rolling hills at the foot of the screen. Decorative only: no touch, no semantics.
 */
@Composable
fun TownBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val u = Zuri.town
    val drift by loop(120_000, rest = 0.3f, label = "clouds")
    val glow by loop(5000, pingPong = true, rest = 0.5f, label = "glow")
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(0f to u.sky[0], 0.3f to u.sky[1], 0.62f to u.sky[2], 1f to u.sky[2]))
            drawLights(u, glow)
            val cloud = if (u.night) Color(0x12FFF6E4) else Color(0xD9FFFFFF)
            val span = size.width * 1.6f
            listOf(Triple(0.10f, 0.060f, 0.34f), Triple(0.55f, 0.145f, 0.24f), Triple(0.86f, 0.250f, 0.18f)).forEachIndexed { i, (x, y, w) ->
                val px = ((x + drift * (1f - i * 0.22f)) % 1f) * span - size.width * 0.3f
                drawCloud(Offset(px, size.height * y), size.width * w, cloud.copy(alpha = cloud.alpha * (1f - i * 0.2f)))
            }
            drawHills(u)
        }
        // Text without an explicit colour reads as ink on this sky.
        CompositionLocalProvider(LocalContentColor provides u.ink) { content() }
    }
}

/** The sun by day; the moon, stars and fireflies at dusk. */
private fun DrawScope.drawLights(u: TownColors, glow: Float) {
    val at = Offset(size.width * 0.86f, size.height * 0.075f)
    if (!u.night) {
        val r = 26.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFD76A), Color.Transparent), at, r * (2.6f + 0.3f * glow)), r * (2.6f + 0.3f * glow), at)
        drawCircle(Color(0xFFFFD25C), r, at)
    } else {
        val r = 20.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(Color(0x40FFF3CF), Color.Transparent), at, r * 3f), r * 3f, at)
        drawCircle(Color(0xFFFFF0C4), r, at)
        drawCircle(u.sky[0], r * 0.86f, at + Offset(-r * 0.48f, -r * 0.28f))
        var x = 7L
        repeat(46) { i ->
            x = (x * 16807) % 2147483647; val sx = x / 2147483647f
            x = (x * 16807) % 2147483647; val sy = x / 2147483647f
            val twinkle = if (i % 3 == 0) 0.35f + 0.65f * glow else 0.55f
            drawCircle(Color(0xFFFFF6DA).copy(alpha = twinkle), (0.7f + (i % 3) * 0.45f).dp.toPx(), Offset(sx * size.width, sy * size.height * 0.46f))
        }
        repeat(9) { i ->
            val fx = ((i * 0.37f + 0.08f) % 1f) * size.width
            val fy = size.height * (0.80f + 0.15f * ((i * 0.53f) % 1f)) - glow * 8.dp.toPx() * (if (i % 2 == 0) 1 else -1)
            drawCircle(Brush.radialGradient(listOf(Color(0x99FFE27A), Color.Transparent), Offset(fx, fy), 9.dp.toPx()), 9.dp.toPx(), Offset(fx, fy))
            drawCircle(Color(0xFFFFEFA8), 1.6.dp.toPx(), Offset(fx, fy))
        }
    }
}

private fun DrawScope.drawHills(u: TownColors) {
    val w = size.width; val h = size.height
    val far = h - 112.dp.toPx(); val near = h - 68.dp.toPx()
    drawPath(Path().apply {
        moveTo(0f, far + 40.dp.toPx())
        cubicTo(w * 0.18f, far - 14.dp.toPx(), w * 0.4f, far + 4.dp.toPx(), w * 0.55f, far + 34.dp.toPx())
        cubicTo(w * 0.72f, far + 62.dp.toPx(), w * 0.84f, far - 8.dp.toPx(), w, far + 8.dp.toPx())
        lineTo(w, h); lineTo(0f, h); close()
    }, u.hills[0])
    drawTree(Offset(w * 0.93f, far + 30.dp.toPx()), 38.dp.toPx(), if (u.night) Color(0xFF235A41) else Color(0xFF7DBD6B))
    drawTree(Offset(w * 0.17f, far + 16.dp.toPx()), 30.dp.toPx(), if (u.night) Color(0xFF235A41) else Color(0xFF8CC873))
    drawPath(Path().apply {
        moveTo(0f, near)
        cubicTo(w * 0.26f, near - 26.dp.toPx(), w * 0.48f, near + 34.dp.toPx(), w * 0.7f, near + 14.dp.toPx())
        cubicTo(w * 0.86f, near - 2.dp.toPx(), w * 0.95f, near + 8.dp.toPx(), w, near + 18.dp.toPx())
        lineTo(w, h); lineTo(0f, h); close()
    }, u.hills[1])
    drawOval(Color(0x14000000), Offset(w * 0.1f, h - 20.dp.toPx()), Size(w * 0.8f, 40.dp.toPx()))
}
