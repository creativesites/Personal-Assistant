package app.zuri.android.core.ui.town

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The town's building blocks in 2D: houses, stalls, trees, clouds and Pip the sunbird. They match
 * the 3D town (feature/town): cream walls, a roof in the neighbour's colour, lit windows.
 */

private val Walls = listOf(Color(0xFFF6E7CC), Color(0xFFF8DCC0), Color(0xFFD8ECE2), Color(0xFFF6DBE4), Color(0xFFDBE4F7), Color(0xFFF9E6AE))
internal val WindowGlow = Color(0xFFFFD76A)
private val WindowDark = Color(0xFF9DC7D8)

/** A wall colour picked the same way every time for [key]. */
internal fun wallFor(key: String): Color = Walls[Math.floorMod(key.hashCode() / 7, Walls.size)]

/**
 * A cottage [w] wide standing on [ground] (its bottom centre). [lit] turns the windows gold (they're
 * waiting on you); [droop] greys the garden (the two of you have gone quiet).
 */
fun DrawScope.drawHouse(ground: Offset, w: Float, roof: Color, wall: Color, lit: Boolean = false, droop: Boolean = false, alpha: Float = 1f) {
    val h = w * 0.56f
    val left = ground.x - w * 0.4f
    val top = ground.y - h
    drawOval(Color(0x330A2A1C).copy(alpha = 0.2f * alpha), Offset(ground.x - w * 0.56f, ground.y - w * 0.09f), Size(w * 1.12f, w * 0.18f))
    drawRoundRect(wall.copy(alpha = alpha), Offset(left, top), Size(w * 0.8f, h), CornerRadius(w * 0.08f))
    drawRoundRect(Color.Black.copy(alpha = 0.07f * alpha), Offset(ground.x + w * 0.22f, top), Size(w * 0.18f, h), CornerRadius(w * 0.08f))
    // Door in the roof colour with a marigold knob.
    drawRoundRect(lerp(roof, Color.Black, 0.3f).copy(alpha = alpha), Offset(ground.x - w * 0.27f, ground.y - h * 0.62f), Size(w * 0.19f, h * 0.62f), CornerRadius(w * 0.09f, w * 0.09f))
    drawCircle(Color(0xFFFFB224).copy(alpha = alpha), w * 0.022f, Offset(ground.x - w * 0.12f, ground.y - h * 0.28f))
    // Window.
    val wx = ground.x + w * 0.05f
    val wy = top + h * 0.28f
    val ws = w * 0.24f
    drawRoundRect(Color.White.copy(alpha = alpha), Offset(wx - w * 0.02f, wy - w * 0.02f), Size(ws + w * 0.04f, ws + w * 0.04f), CornerRadius(w * 0.04f))
    drawRoundRect((if (lit) WindowGlow else WindowDark).copy(alpha = alpha), Offset(wx, wy), Size(ws, ws), CornerRadius(w * 0.025f))
    drawLine(Color.White.copy(alpha = alpha), Offset(wx + ws / 2, wy), Offset(wx + ws / 2, wy + ws), w * 0.018f)
    drawLine(Color.White.copy(alpha = alpha), Offset(wx, wy + ws / 2), Offset(wx + ws, wy + ws / 2), w * 0.018f)
    // Roof, with the chimney behind it.
    drawRoundRect(lerp(wall, Color.Black, 0.22f).copy(alpha = alpha), Offset(ground.x + w * 0.16f, top - w * 0.3f), Size(w * 0.11f, w * 0.22f), CornerRadius(w * 0.02f))
    val roofPath = Path().apply {
        moveTo(ground.x - w * 0.5f, top + w * 0.04f)
        lineTo(ground.x - w * 0.04f, top - w * 0.36f)
        quadraticTo(ground.x, top - w * 0.39f, ground.x + w * 0.04f, top - w * 0.36f)
        lineTo(ground.x + w * 0.5f, top + w * 0.04f)
        quadraticTo(ground.x + w * 0.52f, top + w * 0.09f, ground.x + w * 0.46f, top + w * 0.09f)
        lineTo(ground.x - w * 0.46f, top + w * 0.09f)
        quadraticTo(ground.x - w * 0.52f, top + w * 0.09f, ground.x - w * 0.5f, top + w * 0.04f)
        close()
    }
    drawPath(roofPath, roof.copy(alpha = alpha))
    // Garden: three blooms, or grey stalks when it has gone quiet.
    listOf(-0.46f, 0.42f, 0.54f).forEachIndexed { i, dx ->
        val base = Offset(ground.x + w * dx, ground.y + w * 0.01f)
        val head = base + Offset(if (droop) w * 0.05f else 0f, -w * (if (droop) 0.07f else 0.13f))
        drawLine((if (droop) Color(0xFF8C9A8E) else Color(0xFF2F8F4E)).copy(alpha = alpha), base, head, w * 0.025f, StrokeCap.Round)
        val bloom = if (droop) Color(0xFFA9ADA6) else listOf(Color(0xFFE85D45), Color(0xFFFFB224), Color(0xFFFFFFFF))[i]
        drawCircle(bloom.copy(alpha = alpha), w * 0.045f, head)
    }
}

/** A market stall: two posts, a counter and a striped awning in [awning]. */
fun DrawScope.drawStall(ground: Offset, w: Float, awning: Color, alpha: Float = 1f) {
    drawOval(Color(0x330A2A1C).copy(alpha = 0.2f * alpha), Offset(ground.x - w * 0.54f, ground.y - w * 0.09f), Size(w * 1.08f, w * 0.18f))
    val top = ground.y - w * 0.78f
    listOf(-0.38f, 0.32f).forEach { dx ->
        drawRoundRect(Color(0xFF8A5A34).copy(alpha = alpha), Offset(ground.x + w * dx, top), Size(w * 0.06f, w * 0.78f), CornerRadius(w * 0.03f))
    }
    drawRoundRect(Color(0xFFF6E7CC).copy(alpha = alpha), Offset(ground.x - w * 0.44f, ground.y - w * 0.32f), Size(w * 0.88f, w * 0.32f), CornerRadius(w * 0.06f))
    listOf(Color(0xFFE85D45), Color(0xFFFFB224), Color(0xFF4A9A45), Color(0xFFFFB224)).forEachIndexed { i, c ->
        drawCircle(c.copy(alpha = alpha), w * 0.065f, Offset(ground.x - w * 0.27f + i * w * 0.18f, ground.y - w * 0.35f))
    }
    val stripes = 5
    val sw = w * 0.96f / stripes
    repeat(stripes) { i ->
        val x = ground.x - w * 0.48f + i * sw
        val c = (if (i % 2 == 0) awning else Color(0xFFFFFCF4)).copy(alpha = alpha)
        drawRect(c, Offset(x, top - w * 0.04f), Size(sw, w * 0.2f))
        drawArc(c, 0f, 180f, true, Offset(x, top + w * 0.09f), Size(sw, w * 0.14f))
    }
}

/** A round-headed tree standing on [ground]. */
fun DrawScope.drawTree(ground: Offset, h: Float, leaf: Color, alpha: Float = 1f) {
    drawRoundRect(Color(0xFF8A5A34).copy(alpha = alpha), Offset(ground.x - h * 0.05f, ground.y - h * 0.4f), Size(h * 0.1f, h * 0.4f), CornerRadius(h * 0.05f))
    drawCircle(leaf.copy(alpha = alpha), h * 0.3f, Offset(ground.x, ground.y - h * 0.62f))
    drawCircle(lerp(leaf, Color.White, 0.18f).copy(alpha = alpha), h * 0.19f, Offset(ground.x - h * 0.09f, ground.y - h * 0.72f))
}

/** A puffy cloud [w] wide with its middle at [at]. */
fun DrawScope.drawCloud(at: Offset, w: Float, color: Color) {
    val h = w * 0.3f
    drawRoundRect(color, Offset(at.x - w / 2, at.y), Size(w, h), CornerRadius(h / 2))
    drawCircle(color, h * 0.72f, Offset(at.x - w * 0.14f, at.y + h * 0.1f))
    drawCircle(color, h * 0.54f, Offset(at.x + w * 0.18f, at.y + h * 0.16f))
}

/** Pip, the town's sunbird, centred on [c] with body radius [r]. [flap] is −1..1. */
fun DrawScope.drawPip(c: Offset, r: Float, flap: Float = 0f, facingLeft: Boolean = false) {
    val d = if (facingLeft) -1f else 1f
    val teal = Color(0xFF12806A)
    fun at(x: Float, y: Float) = Offset(c.x + d * r * x, c.y + r * y)
    // Tail.
    drawPath(Path().apply {
        val a = at(-0.7f, 0.2f); val b = at(-1.55f, -0.1f); val e = at(-1.45f, 0.55f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(e.x, e.y); close()
    }, Color(0xFF063F32))
    // Body and belly.
    drawCircle(teal, r, c)
    drawCircle(Color(0xFFFFB224), r * 0.62f, at(0.18f, 0.34f))
    // Head tuft.
    drawCircle(Color(0xFF14917A), r * 0.2f, at(0.05f, -1.02f))
    drawCircle(Color(0xFF14917A), r * 0.14f, at(0.32f, -1.0f))
    // Beak.
    drawPath(Path().apply {
        val a = at(0.86f, -0.34f); val b = at(1.6f, -0.1f); val e = at(0.9f, 0.04f)
        moveTo(a.x, a.y); quadraticTo(at(1.34f, -0.4f).x, at(1.34f, -0.4f).y, b.x, b.y); lineTo(e.x, e.y); close()
    }, Color(0xFFE85D45))
    // Eye.
    drawCircle(Color.White, r * 0.25f, at(0.46f, -0.34f))
    drawCircle(Color(0xFF0F2A24), r * 0.15f, at(0.52f, -0.33f))
    drawCircle(Color.White, r * 0.05f, at(0.57f, -0.39f))
    // Wing.
    rotate(d * (-18f + 34f * flap), at(-0.1f, 0.0f)) {
        drawOval(Color(0xFF0B5C4C), Offset(c.x - r * (if (facingLeft) 0.05f else 0.85f), c.y - r * 0.12f), Size(r * 0.9f, r * 0.55f))
    }
}

/** Pip as a standalone composable, gently flapping. */
@Composable
fun Pip(size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val v by loop(700, pingPong = true, rest = 0.5f, label = "pip")
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension * 0.31f
        drawPip(Offset(this.size.width * 0.5f, this.size.height * 0.52f + (v - 0.5f) * r * 0.2f), r, v * 2 - 1)
    }
}
