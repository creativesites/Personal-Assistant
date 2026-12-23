package app.zuri.android.feature.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Bricolage
import app.zuri.android.core.ui.theme.Jakarta
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.drawHouse
import app.zuri.android.core.ui.town.drawPip
import app.zuri.android.core.ui.town.drawTree
import app.zuri.android.core.ui.town.loop
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Something on the street ahead: an event or a due promise, at its time. */
internal data class StreetStop(val atMillis: Long, val label: String, val color: Color)

private const val HOUR_MS = 60L * 60 * 1000
private const val AHEAD_HOURS = 16f

private data class Sign(val x: Float, val box: Rect, val name: TextLayoutResult, val time: TextLayoutResult, val color: Color)

/**
 * Today's picture: the street of your day. Pip stands at "now" on the left; what's coming up is
 * signposted along the road in the order you'll reach it (the next 16 hours; anything later waits at
 * the far end). Above, the sun sits where it is on its way from 6 in the morning to 8 at night.
 */
@Composable
internal fun DayStreet(nowMillis: Long, stops: List<StreetStop>, description: String, modifier: Modifier = Modifier) {
    val u = Zuri.town
    val hop by loop(900, pingPong = true, rest = 0f, label = "streetHop")
    val flap by loop(280, pingPong = true, rest = 0.6f, label = "streetFlap")
    val measurer = rememberTextMeasurer()
    val zone = remember { ZoneId.systemDefault() }
    val now = remember(nowMillis) { Instant.ofEpochMilli(nowMillis).atZone(zone) }
    val nowHour = now.hour + now.minute / 60f
    val signStyle = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = u.ink)
    val timeStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = u.inkSoft)

    Canvas(modifier.fillMaxWidth().height(226.dp).semantics { contentDescription = description }) {
        val w = size.width
        val road = 176.dp.toPx()
        val start = w * 0.13f
        val end = w * 0.90f

        // The sun's way across the day (the moon takes over after dark, up at the top).
        val arcTop = 20.dp.toPx()
        val arc = Rect(w * 0.08f, arcTop, w * 0.92f, arcTop + 180.dp.toPx())
        drawArc(
            u.inkMuted.copy(alpha = 0.35f), 180f, 180f, false, arc.topLeft, arc.size,
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 9.dp.toPx()))),
        )
        val daylight = nowHour in 6f..20f
        val along = if (daylight) (nowHour - 6f) / 14f else 0.5f
        val a = PI + along.coerceIn(0.04f, 0.96f) * PI
        val body = Offset(arc.center.x + (arc.width / 2 * cos(a)).toFloat(), arc.center.y + (arc.height / 2 * sin(a)).toFloat())
        if (daylight) {
            drawCircle(Color(0x55FFCF4D), 26.dp.toPx(), body)
            drawCircle(Color(0xFFFFC02E), 17.dp.toPx(), body)
        } else {
            drawCircle(Color(0x33FFF3CF), 24.dp.toPx(), body)
            drawCircle(Color(0xFFFFF0C4), 15.dp.toPx(), body)
            drawCircle(u.sky[0], 13.dp.toPx(), body + Offset(-7.dp.toPx(), -4.dp.toPx()))
        }

        // Verge, then the road.
        drawRoundRect(if (u.night) Color(0xFF1C4A33) else Color(0xFFBCE3A2), Offset(4.dp.toPx(), road - 14.dp.toPx()), Size(w - 8.dp.toPx(), 36.dp.toPx()), CornerRadius(18.dp.toPx()))
        drawRoundRect(if (u.night) Color(0xFF6E5B3E) else Color(0xFFEBD6A6), Offset(4.dp.toPx(), road - 6.dp.toPx()), Size(w - 8.dp.toPx(), 18.dp.toPx()), CornerRadius(9.dp.toPx()))
        drawLine(
            Color.White.copy(alpha = if (u.night) 0.35f else 0.85f), Offset(16.dp.toPx(), road + 3.dp.toPx()), Offset(w - 16.dp.toPx(), road + 3.dp.toPx()),
            2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 10.dp.toPx())),
        )

        val leaf = if (u.night) Color(0xFF2A6B48) else Color(0xFF5FA653)
        if (stops.isEmpty()) {
            drawTree(Offset(w * 0.40f, road - 8.dp.toPx()), 52.dp.toPx(), leaf)
            drawHouse(Offset(w * 0.66f, road - 8.dp.toPx()), 58.dp.toPx(), Color(0xFFD95B3E), Color(0xFFF9E6AE), lit = u.night)
            drawTree(Offset(w * 0.86f, road - 8.dp.toPx()), 40.dp.toPx(), leaf)
        }

        // Signposts, nearest first; each takes the lowest height where its sign doesn't cover another.
        // The square root spreads the next few hours out, where most things are.
        val signs = mutableListOf<Sign>()
        stops.sortedBy { it.atMillis }.take(5).forEach { stop ->
            val hours = ((stop.atMillis - nowMillis).toFloat() / HOUR_MS).coerceIn(0f, AHEAD_HOURS)
            val x = start + 36.dp.toPx() + (end - start - 36.dp.toPx()) * sqrt(hours / AHEAD_HOURS)
            val name = measurer.measure(if (stop.label.length > 14) stop.label.take(13) + "…" else stop.label, signStyle)
            val at = Instant.ofEpochMilli(stop.atMillis).atZone(zone)
            val time = measurer.measure("%02d:%02d".format(at.hour, at.minute), timeStyle)
            val bw = maxOf(name.size.width, time.size.width) + 16.dp.toPx()
            val bh = name.size.height + time.size.height + 6.dp.toPx()
            val left = (x - bw / 2).coerceIn(2.dp.toPx(), w - bw - 2.dp.toPx())
            val box = listOf(58.dp, 100.dp, 142.dp)
                .map { up -> Rect(left, road - up.toPx(), left + bw, road - up.toPx() + bh) }
                .firstOrNull { r -> signs.none { it.box.overlaps(r.inflate(3.dp.toPx())) } }
            if (box != null) signs += Sign(x, box, name, time, stop.color)
        }
        // All the posts first, so none is drawn across another stop's sign.
        signs.forEach { drawLine(Color(0xFF8A5A34), Offset(it.x, it.box.bottom), Offset(it.x, road - 2.dp.toPx()), 3.dp.toPx(), StrokeCap.Round) }
        signs.forEach { (_, box, name, time, color) ->
            drawRoundRect(u.edge, box.topLeft + Offset(0f, 3.dp.toPx()), box.size, CornerRadius(10.dp.toPx()))
            drawRoundRect(u.card, box.topLeft, box.size, CornerRadius(10.dp.toPx()))
            drawRoundRect(color, Offset(box.left + 6.dp.toPx(), box.top - 2.dp.toPx()), Size(box.width - 12.dp.toPx(), 4.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawText(name, topLeft = Offset(box.center.x - name.size.width / 2, box.top + 3.dp.toPx()))
            drawText(time, topLeft = Offset(box.center.x - time.size.width / 2, box.top + 3.dp.toPx() + name.size.height))
        }

        // Pip at "now".
        drawPip(Offset(start, road - 17.dp.toPx() - hop * 6.dp.toPx()), 14.dp.toPx(), flap * 2 - 1)
        val label = measurer.measure("%02d:%02d".format(now.hour, now.minute), timeStyle.copy(color = u.ink, fontSize = 12.sp))
        drawText(label, topLeft = Offset(start - label.size.width / 2, road + 26.dp.toPx()))
    }
}
