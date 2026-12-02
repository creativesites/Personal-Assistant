package app.zuri.android.core.ui.universe

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.PlanetSkin
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.SpaceGrotesk

/** The Ignition world: violet, banded, ringed (spec §4.1). */
val IgnitionSkin = PlanetSkin(Color(0xFFC9BBFF), Color(0xFF8C6BFF), Color(0xFF160C45))

/**
 * The Ignition hero (spec §4.1): a banded, ringed planet with two moons, floating above the sky
 * inside a breathing atmosphere. Used where Zuri opens: sign-in and the app lock. Decorative only.
 */
@Composable
fun PlanetHero(modifier: Modifier = Modifier, size: Dp = 176.dp, height: Dp = 300.dp) {
    val float by loop(6000, pingPong = true, rest = 0.5f, label = "heroFloat")
    val atmo = loop(5000, pingPong = true, rest = 0.5f, label = "heroAtmo")
    val bands = loop(14_000, label = "heroBands")
    OrbitSystem(
        bodies = listOf(
            OrbitBody("moon", PlanetSkin(Color.White, Color(0xFF7DF9FF), Color(0xFF137C8A)), 18.dp, size * 0.85f, 0.35f, speed = 2),
            OrbitBody("moon2", PlanetSkin(Color(0xFFFFF4E0), Color(0xFFFFB86B), Color(0xFF8A4A12)), 12.dp, size * 0.98f, 3.49f, speed = 1),
        ),
        rings = listOf(
            OrbitRing(size * 0.98f, Color.White.copy(alpha = 0.28f), dashed = true),
            OrbitRing(size * 0.85f, Color(0xFF7DF9FF).copy(alpha = 0.6f), width = 2.dp),
            OrbitRing(size * 0.72f, Color(0xFFFFAADC).copy(alpha = 0.16f), width = 9.dp),
        ),
        center = IgnitionSkin,
        centerSize = size,
        height = height,
        tiltDeg = 76f,
        periodMs = 17_000,
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {}.graphicsLayer { translationY = -(float * 9.dp.toPx()) },
        beforeCenter = { c, r ->
            // The atmosphere: a violet-to-cyan halo that slowly breathes.
            val v = atmo.value
            val ar = r * 1.7f * (1f + 0.1f * v)
            drawCircle(
                Brush.radialGradient(
                    0.45f to Color(0xFF8C6BFF).copy(alpha = 0.55f * (0.6f + 0.4f * v)),
                    0.7f to Color(0xFF3EE6E0).copy(alpha = 0.15f * (0.6f + 0.4f * v)),
                    1f to Color.Transparent,
                    center = c, radius = ar,
                ),
                ar, c,
            )
        },
        afterCenter = { c, r ->
            // Cloud bands drifting across the face, then the night side darkening them.
            val sphere = Path().apply { addOval(Rect(c, r)) }
            clipPath(sphere) {
                rotate(-10f, c) {
                    val period = 32.dp.toPx() * (r * 2 / 176.dp.toPx()).coerceAtLeast(0.5f)
                    val shift = bands.value * period
                    var y = c.y - r * 1.4f + shift - period
                    while (y < c.y + r * 1.4f) {
                        drawRect(Color(0x477DF9FF), Offset(c.x - r * 1.5f, y + period * 0.44f), Size(r * 3f, period * 0.12f))
                        drawRect(Color(0x33FF96D2), Offset(c.x - r * 1.5f, y + period * 0.62f), Size(r * 3f, period * 0.22f))
                        y += period
                    }
                }
                drawCircle(
                    Brush.radialGradient(
                        0f to Color(0xD903040B), 0.6f to Color(0x2603040B), 1f to Color.Transparent,
                        center = Offset(c.x + 0.56f * r, c.y + 0.64f * r), radius = r * 1.4f,
                    ),
                    r, c,
                )
            }
        },
    )
}

/** The glowing Zuri wordmark under the Ignition planet (spec §4.1). [label] is read instead of "Zuri". */
@Composable
fun Wordmark(modifier: Modifier = Modifier, label: String? = null) {
    val u = app.zuri.android.core.ui.theme.Zuri.universe
    androidx.compose.material3.Text(
        "Zuri",
        modifier.semantics {
            heading()
            if (label != null) contentDescription = label
        },
        style = TextStyle(
            fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 66.sp, lineHeight = 70.sp, letterSpacing = (-3).sp,
            color = u.ink, shadow = Shadow(u.nebula.copy(alpha = if (u.night) 0.75f else 0.35f), blurRadius = 48f),
        ),
    )
}
