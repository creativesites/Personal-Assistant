package app.zuri.android.core.ui.town

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Bricolage
import app.zuri.android.core.ui.theme.FolkSkin
import app.zuri.android.core.ui.theme.TownColors
import app.zuri.android.core.ui.theme.Zuri
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What stands on a spot: a person's house, a market stall, a round token, or Pip. */
enum class SpotShape { House, Stall, Token, Pip }

/**
 * One place in the village. [radius] is in dp from the middle and [angle0] is where on that ring it
 * stands. [label] is drawn on the roof or token; [name] on a sign underneath. [pulse] means it's
 * waiting on you (ripples and lit windows); [droop] that it has gone quiet (a grey garden).
 */
data class TownSpot(
    val key: String,
    val skin: FolkSkin,
    val size: Dp,
    val radius: Dp,
    val angle0: Float,
    val label: String = "",
    val pulse: Boolean = false,
    val selected: Boolean = false,
    /** A real profile picture, shown in a round frame above the spot. */
    val image: ImageBitmap? = null,
    val shape: SpotShape = SpotShape.House,
    val name: String = "",
    val droop: Boolean = false,
)

/** A ring path around the middle: stepping stones when [dashed]. */
data class TownPath(val radius: Dp, val color: Color, val dashed: Boolean = false, val width: Dp = 1.dp)

/**
 * A little village on a round meadow, seen from above at an angle: [spots] stand around [center] on
 * ring [paths], nearer the middle meaning closer. Spots at the back are drawn first, so the ones in
 * front overlap them. A tap picks the front-most spot under the finger (at least a 48dp target).
 */
@Composable
fun Village(
    spots: List<TownSpot>,
    paths: List<TownPath>,
    center: FolkSkin,
    centerSize: Dp,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    tiltDeg: Float = 62f,
    centerShape: SpotShape = SpotShape.House,
    centerLabel: String = "",
    description: String = "",
    onSpot: (String) -> Unit = {},
    onCenter: () -> Unit = {},
) {
    val bob by loop(2600, pingPong = true, rest = 0.5f, label = "villageBob")
    val pulse by loop(1800, rest = 0.3f, label = "villagePulse")
    val u = Zuri.town
    val measurer = rememberTextMeasurer()
    val latest by rememberUpdatedState(spots)
    val squash = maxOf(0.46f, cos(Math.toRadians(tiltDeg.toDouble())).toFloat())
    val reach = maxOf(paths.maxOfOrNull { it.radius } ?: 0.dp, spots.maxOfOrNull { it.radius } ?: 0.dp, 96.dp)

    Canvas(
        modifier.fillMaxWidth().height(height)
            .semantics { if (description.isNotEmpty()) contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val k = fit(size.width.toFloat(), reach.toPx(), 34.dp.toPx())
                    val hit = latest.map { it to place(it, c, k, squash, density) }
                        .filter { (s, at) -> hypot(tap.x - at.x, tap.y - (at.y - s.size.toPx() * 0.35f)) <= maxOf(24.dp.toPx(), s.size.toPx() * 0.75f) }
                        .maxByOrNull { it.second.y }
                    when {
                        hit != null -> onSpot(hit.first.key)
                        hypot(tap.x - c.x, tap.y - c.y) <= maxOf(24.dp.toPx(), centerSize.toPx() * 0.75f) -> onCenter()
                    }
                }
            },
    ) {
        val c = Offset(size.width / 2, size.height / 2)
        val k = fit(size.width, reach.toPx(), 34.dp.toPx())
        meadow(u, c, reach.toPx() * k, squash)
        paths.forEach { p ->
            val rx = p.radius.toPx() * k; val ry = rx * squash
            drawOval(
                p.color.copy(alpha = 0.55f), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2),
                style = Stroke(
                    (if (p.dashed) 3.dp else 5.dp).toPx(), cap = StrokeCap.Round,
                    pathEffect = if (p.dashed) PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 11.dp.toPx())) else null,
                ),
            )
        }
        val placed = spots.map { it to place(it, c, k, squash, density) }.sortedBy { it.second.y }
        placed.filter { it.second.y < c.y }.forEach { (s, at) -> spot(u, s, at, bob, pulse, measurer) }
        middle(center, centerShape, c, centerSize.toPx(), bob)
        if (centerLabel.isNotEmpty()) sign(u, centerLabel, c + Offset(0f, 4.dp.toPx()), measurer)
        placed.filter { it.second.y >= c.y }.forEach { (s, at) -> spot(u, s, at, bob, pulse, measurer) }
    }
}

/** Shrinks the village to fit a narrow screen. */
private fun fit(width: Float, reach: Float, margin: Float): Float = minOf(1f, (width / 2 - margin) / reach)

private fun place(s: TownSpot, c: Offset, k: Float, squash: Float, density: Float): Offset {
    val r = s.radius.value * density * k
    return Offset(c.x + r * cos(s.angle0), c.y + r * sin(s.angle0) * squash)
}

/** The round meadow the village stands on, with a few trees at its edge. */
private fun DrawScope.meadow(u: TownColors, c: Offset, reach: Float, squash: Float) {
    val rx = minOf(reach + 30.dp.toPx(), size.width / 2 - 4.dp.toPx())
    val ry = minOf(rx * squash + 26.dp.toPx(), size.height / 2 - 6.dp.toPx())
    drawOval(if (u.night) Color(0xFF0C2419) else Color(0xFF8FBF78), Offset(c.x - rx, c.y - ry + 9.dp.toPx()), Size(rx * 2, ry * 2))
    drawOval(if (u.night) Color(0xFF1C4A33) else Color(0xFFBCE3A2), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
    drawOval(Color.White.copy(alpha = if (u.night) 0.04f else 0.2f), Offset(c.x - rx * 0.66f, c.y - ry * 0.66f), Size(rx * 1.32f, ry * 1.32f))
    val leaf = if (u.night) Color(0xFF2A6B48) else Color(0xFF5FA653)
    listOf(3.55, 4.3, 5.45).forEachIndexed { i, a ->
        drawTree(Offset(c.x + rx * 0.9f * cos(a).toFloat(), c.y + ry * 0.9f * sin(a).toFloat()), (24 + i * 4).dp.toPx(), leaf)
    }
}

private fun DrawScope.middle(skin: FolkSkin, shape: SpotShape, c: Offset, size: Float, bob: Float) {
    when (shape) {
        SpotShape.House -> drawHouse(c + Offset(0f, size * 0.36f), size * 1.3f, skin.body, Color(0xFFF9E6AE), lit = true)
        SpotShape.Stall -> drawStall(c + Offset(0f, size * 0.38f), size * 1.35f, skin.body)
        SpotShape.Token -> drawFace(c, size / 2, skin, glow = true)
        SpotShape.Pip -> {
            drawOval(Color(0xFF8A5A34), Offset(c.x - size * 0.5f, c.y + size * 0.14f), Size(size, size * 0.36f))
            drawOval(Color(0xFFB07A48), Offset(c.x - size * 0.4f, c.y + size * 0.12f), Size(size * 0.8f, size * 0.24f))
            drawPip(c + Offset(0f, -size * 0.1f + (bob - 0.5f) * size * 0.1f), size * 0.36f, bob * 2 - 1)
        }
    }
}

private fun DrawScope.spot(u: TownColors, s: TownSpot, at: Offset, bob: Float, pulse: Float, measurer: TextMeasurer) {
    val w = s.size.toPx()
    if (s.pulse || s.selected) {
        val t = if (s.pulse) pulse else 0f
        val rx = w * (0.62f + 0.4f * t)
        drawOval(
            Color(0xFFFFB224).copy(alpha = if (s.selected) 1f else 0.9f * (1 - t)), Offset(at.x - rx, at.y - rx * 0.34f), Size(rx * 2, rx * 0.68f),
            style = Stroke((if (s.selected) 3.dp else 2.dp).toPx()),
        )
    }
    // Where the picture or label sits, and how high the thing stands.
    var crown = w
    when (s.shape) {
        SpotShape.House -> {
            drawHouse(at, w * 1.18f, s.skin.body, wallFor(s.key), lit = s.pulse, droop = s.droop)
            crown = w * 1.1f
            if (s.image == null && s.label.isNotEmpty()) text(s.label, at + Offset(0f, -w * 0.78f), w * 0.26f, Color.White, measurer)
        }
        SpotShape.Stall -> { drawStall(at, w * 1.3f, s.skin.body); crown = w * 1.1f }
        SpotShape.Token -> {
            val c = at + Offset(0f, -w * 0.6f - (bob - 0.5f) * 4.dp.toPx())
            drawOval(Color(0x2A0A2A1C), Offset(at.x - w * 0.32f, at.y - w * 0.07f), Size(w * 0.64f, w * 0.15f))
            drawFace(c, w / 2, s.skin, glow = s.selected)
            if (s.label.isNotEmpty()) text(s.label, c - Offset(0f, w * 0.045f), w * 0.4f, Color.White, measurer)
            crown = w * 1.1f
        }
        SpotShape.Pip -> drawPip(at - Offset(0f, w * 0.5f), w * 0.36f, bob * 2 - 1)
    }
    s.image?.let { img -> portrait(img, at + Offset(0f, -crown - w * 0.2f - (bob - 0.5f) * 3.dp.toPx()), w * 0.34f, s.skin) }
    if (s.name.isNotEmpty()) sign(u, s.name, at + Offset(0f, 3.dp.toPx()), measurer)
}

private fun DrawScope.portrait(img: ImageBitmap, c: Offset, r: Float, skin: FolkSkin) {
    drawCircle(skin.shadow, r + 2.dp.toPx(), c + Offset(0f, 2.dp.toPx()))
    drawCircle(Color.White, r + 2.dp.toPx(), c)
    clipPath(Path().apply { addOval(Rect(c, r)) }) {
        drawImage(
            img, srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = IntSize((2 * r).toInt(), (2 * r).toInt()),
        )
    }
}

/** A little paper name sign with its top centre at [top]. */
private fun DrawScope.sign(u: TownColors, value: String, top: Offset, measurer: TextMeasurer) {
    val layout = measurer.measure(value.take(14), TextStyle(color = u.ink, fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = 11.sp))
    val pad = Offset(8.dp.toPx(), 3.dp.toPx())
    val box = Size(layout.size.width + pad.x * 2, layout.size.height + pad.y * 2)
    val at = Offset((top.x - box.width / 2).coerceIn(0f, maxOf(0f, size.width - box.width)), top.y)
    drawRoundRect(u.edge, at + Offset(0f, 2.dp.toPx()), box, CornerRadius(box.height / 2))
    drawRoundRect(u.card, at, box, CornerRadius(box.height / 2))
    drawText(layout, topLeft = at + pad)
}

private fun DrawScope.text(value: String, at: Offset, sizePx: Float, color: Color, measurer: TextMeasurer) {
    val layout = measurer.measure(value, TextStyle(color = color, fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = (sizePx / density).sp))
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}

/** Golden-angle placement, so neighbours never clump. */
fun villageAngle(index: Int): Float = ((index * 137.5 + 20) % 360 * PI / 180).toFloat()
