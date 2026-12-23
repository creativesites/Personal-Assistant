package app.zuri.android.feature.today

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Jakarta
import app.zuri.android.core.ui.theme.FolkSkin
import app.zuri.android.core.ui.theme.SunSkin
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.drawFace
import app.zuri.android.core.ui.town.loop
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Something placed on the day ring: an event or a due promise, at its time. */
internal data class OrreryMoon(val atMillis: Long, val label: String, val color: Color)

private const val DAY_MS = 24L * 60 * 60 * 1000
private val MoonSkin = FolkSkin(Color(0xFFF4F6FF), Color(0xFFB9C3E6), Color(0xFF39436A))

/**
 * Today's hero: the owner's sun inside a tilted 24-hour ring. "Now" is always at the front, as a
 * comet with the last hours trailing behind it; the coming hours run to the right and round the
 * back. The ring is coloured by the sky at each hour (night, dawn, day, dusk) and what's coming up
 * sits on it as moons. Halves behind the sun are drawn first, so the ring really passes behind it.
 * The whole system leans a little as the phone tilts (off when animations are off).
 */
@Composable
internal fun DayOrrery(dayPart: DayPart, nowMillis: Long, moons: List<OrreryMoon>, description: String, modifier: Modifier = Modifier) {
    val u = Zuri.town
    val tilt by rememberDeviceTilt()
    val spin by loop(90_000, label = "orrery-dust")
    val breathe by loop(4200, pingPong = true, rest = 0.5f, label = "orrery-sun")
    val measurer = rememberTextMeasurer()
    val zone = remember { ZoneId.systemDefault() }
    val labelStyle = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = u.inkSoft)
    val nowStyle = labelStyle.copy(color = u.ink, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    val sunSkin = if (dayPart == DayPart.Evening) MoonSkin else SunSkin
    val nowText = remember(nowMillis) { Instant.ofEpochMilli(nowMillis).atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) } }

    Canvas(modifier.fillMaxWidth().height(268.dp).semantics { contentDescription = description }) {
        val w = size.width
        val c = Offset(w / 2 + tilt.x * 10.dp.toPx(), size.height * 0.5f + tilt.y * 6.dp.toPx())
        val ringR = w * 0.41f
        // How flat the ring looks: 0 = edge on, 1 = face on.
        val k = (0.30f + tilt.y * 0.07f).coerceIn(0.2f, 0.42f)
        fun at(theta: Double, r: Float = ringR) = Offset(c.x + r * cos(theta).toFloat(), c.y + r * sin(theta).toFloat() * k)
        fun thetaOf(t: Long) = PI / 2 - (t - nowMillis).toDouble() / DAY_MS * 2 * PI
        fun hourAt(theta: Double): Float {
            val t = nowMillis + ((PI / 2 - theta) / (2 * PI) * DAY_MS).toLong()
            val z = Instant.ofEpochMilli(t).atZone(zone)
            return z.hour + z.minute / 60f
        }

        // Orbit dust: a slow outer halo of motes, dimmer behind.
        val dustR = ringR * 1.16f
        repeat(48) { i ->
            val th = i / 48.0 * 2 * PI + spin * 2 * PI
            val depth = sin(th).toFloat()
            if (depth < 0) drawCircle(u.marigold.copy(alpha = 0.10f + 0.06f * (i % 3)), (1.1f + (i % 3) * 0.5f).dp.toPx(), at(th, dustR))
        }

        drawRing(u.night, ringR, k, c, back = true, ::hourAt)
        // Moons behind the sun.
        moons.forEach { m -> val th = thetaOf(m.atMillis); if (sin(th) < 0) drawMoon(at(th), m.color, sin(th).toFloat(), this) }

        // The sun (the owner) with a breathing corona.
        val sunR = w * 0.105f
        val corona = sunR * (1.9f + 0.25f * breathe)
        drawCircle(Brush.radialGradient(listOf(sunSkin.body.copy(alpha = 0.42f), Color.Transparent), c, corona), corona, c)
        repeat(12) { i ->
            val a = i / 12.0 * 2 * PI + spin * PI
            val r1 = sunR * 1.25f; val r2 = sunR * (1.55f + 0.18f * ((i % 2) * breathe))
            drawLine(sunSkin.highlight.copy(alpha = 0.22f), Offset(c.x + r1 * cos(a).toFloat(), c.y + r1 * sin(a).toFloat()), Offset(c.x + r2 * cos(a).toFloat(), c.y + r2 * sin(a).toFloat()), 2.dp.toPx(), StrokeCap.Round)
        }
        drawFace(c, sunR, sunSkin, glow = false)

        drawRing(u.night, ringR, k, c, back = false, ::hourAt)
        repeat(48) { i ->
            val th = i / 48.0 * 2 * PI + spin * 2 * PI
            val depth = sin(th).toFloat()
            if (depth >= 0) drawCircle(u.marigold.copy(alpha = 0.18f + 0.2f * depth), (1.3f + (i % 3) * 0.6f).dp.toPx(), at(th, dustR))
        }

        // Moons in front, labelled when they're near the front. A label goes below its moon, else
        // above, else is left out, so labels never overlap each other or the "now" time.
        val taken = mutableListOf(androidx.compose.ui.geometry.Rect(at(PI / 2) - Offset(28.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(56.dp.toPx(), 32.dp.toPx())))
        moons.sortedByDescending { sin(thetaOf(it.atMillis)) }.forEach { m ->
            val th = thetaOf(m.atMillis); val d = sin(th).toFloat()
            if (d >= 0) {
                val p = at(th)
                drawMoon(p, m.color, d, this)
                if (d > 0.25f) {
                    val layout = measurer.measure(m.label.take(18), labelStyle)
                    val lw = layout.size.width.toFloat(); val lh = layout.size.height.toFloat()
                    val x = (p.x - lw / 2).coerceIn(0f, w - lw)
                    val spot = listOf(p.y + 9.dp.toPx(), p.y - 9.dp.toPx() - lh)
                        .map { y -> androidx.compose.ui.geometry.Rect(x, y, x + lw, y + lh) }
                        .firstOrNull { r -> taken.none { it.overlaps(r) } }
                    if (spot != null) { taken += spot; drawText(layout, topLeft = spot.topLeft) }
                }
            }
        }

        // The comet: now, with the last two hours trailing to the left.
        val head = at(PI / 2)
        repeat(18) { i ->
            val th = PI / 2 + (i + 1) * (PI / 6) / 18
            drawCircle(u.brook.copy(alpha = 0.55f * (1 - i / 18f)), (4.5f - i * 0.2f).dp.toPx(), at(th))
        }
        drawCircle(Brush.radialGradient(listOf(u.brook.copy(alpha = 0.7f), Color.Transparent), head, 18.dp.toPx()), 18.dp.toPx(), head)
        drawCircle(Color.White, 4.5.dp.toPx(), head)
        val nowLayout = measurer.measure(nowText, nowStyle)
        drawText(nowLayout, topLeft = Offset(head.x - nowLayout.size.width / 2, head.y + 12.dp.toPx()))
    }
}

/** One half of the day ring, in 96 segments: thicker and brighter in front, faint behind. */
private fun DrawScope.drawRing(night: Boolean, r: Float, k: Float, c: Offset, back: Boolean, hourAt: (Double) -> Float) {
    val n = 96
    for (i in 0 until n) {
        val a0 = i / n.toDouble() * 2 * PI
        val a1 = (i + 1) / n.toDouble() * 2 * PI
        val depth = sin((a0 + a1) / 2).toFloat()
        if (back != depth < 0) continue
        val col = skyColorAt(hourAt((a0 + a1) / 2), night)
        val alpha = if (back) 0.18f + 0.12f * (1 + depth) else 0.45f + 0.5f * depth
        drawLine(
            col.copy(alpha = alpha),
            Offset(c.x + r * cos(a0).toFloat(), c.y + r * sin(a0).toFloat() * k),
            Offset(c.x + r * cos(a1).toFloat(), c.y + r * sin(a1).toFloat() * k),
            (if (back) 1.5f else 2f + 3.5f * depth).dp.toPx(), StrokeCap.Round,
        )
    }
}

private fun drawMoon(p: Offset, color: Color, depth: Float, scope: DrawScope) = with(scope) {
    val r = (5f + 3.5f * (depth + 1) / 2).dp.toPx()
    val skin = FolkSkin(lerp(color, Color.White, 0.55f), color, lerp(color, Color.Black, 0.6f))
    drawFace(p, r, skin, glow = depth > 0, alpha = if (depth < 0) 0.45f else 1f)
}

/** The sky at an hour of the day: night, dawn, day, dusk. */
private fun skyColorAt(h: Float, night: Boolean): Color {
    val deep = if (night) Color(0xFF6A5BFF) else Color(0xFF4F46E5)
    val dawn = Color(0xFFFF8A5B)
    val day = Color(0xFFFFC857)
    val dusk = Color(0xFFE0569B)
    return when {
        h < 4.5f -> deep
        h < 6.5f -> lerp(deep, dawn, (h - 4.5f) / 2f)
        h < 9f -> lerp(dawn, day, (h - 6.5f) / 2.5f)
        h < 16f -> day
        h < 18.5f -> lerp(day, dusk, (h - 16f) / 2.5f)
        h < 21f -> lerp(dusk, deep, (h - 18.5f) / 2.5f)
        else -> deep
    }
}

/**
 * The phone's tilt, -1..1 on each axis and smoothed, from the gravity sensor (no permission). Zero
 * when animations are off, in previews and where there's no sensor.
 */
@Composable
internal fun rememberDeviceTilt(): State<Offset> {
    val state = remember { mutableStateOf(Offset.Zero) }
    val reduced = Zuri.motion.reduced || LocalInspectionMode.current
    val context = LocalContext.current
    if (!reduced) DisposableEffect(Unit) {
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = (-e.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                // Phones are usually held at about 45°: treat that as level.
                val y = (e.values[1] / SensorManager.GRAVITY_EARTH - 0.7f).coerceIn(-1f, 1f)
                val p = state.value
                val n = Offset(p.x + (x - p.x) * 0.1f, p.y + (y - p.y) * 0.1f)
                if (abs(n.x - p.x) > 0.002f || abs(n.y - p.y) > 0.002f) state.value = n
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }
    return state
}
