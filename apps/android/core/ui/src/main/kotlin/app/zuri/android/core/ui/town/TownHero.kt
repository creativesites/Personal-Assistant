package app.zuri.android.core.ui.town

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Bricolage
import app.zuri.android.core.ui.theme.Zuri
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The picture of the town where Zuri opens (sign-in and the app lock): a small round hill of
 * cottages with Pip looping above it. [size] is the hill's width scale. Decorative only.
 */
@Composable
fun TownHero(modifier: Modifier = Modifier, size: Dp = 176.dp, height: Dp = 300.dp) {
    val u = Zuri.town
    val fly by loop(7000, rest = 0.12f, label = "heroFly")
    val flap by loop(260, pingPong = true, rest = 0.6f, label = "heroFlap")
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val s = minOf(size.toPx() / 176f, this.size.height / 290f, this.size.width / 340f)
        val c = Offset(this.size.width / 2, this.size.height * 0.64f)
        val rx = 150 * s; val ry = 58 * s
        // The island: an earth rim under a grassy top.
        drawOval(if (u.night) Color(0xFF3A2A1C) else Color(0xFFC99A66), Offset(c.x - rx * 0.96f, c.y - ry + 30 * s), Size(rx * 1.92f, ry * 2))
        drawOval(if (u.night) Color(0xFF0C2419) else Color(0xFF86B86F), Offset(c.x - rx, c.y - ry + 12 * s), Size(rx * 2, ry * 2))
        drawOval(if (u.night) Color(0xFF1C4A33) else Color(0xFFBCE3A2), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2))
        drawArc(Color(0xFFF2DFB0).copy(alpha = if (u.night) 0.4f else 1f), 40f, 100f, false, Offset(c.x - rx * 0.6f, c.y - ry * 0.55f), Size(rx * 1.2f, ry * 1.3f), style = Stroke(9 * s, cap = StrokeCap.Round))
        val leaf = if (u.night) Color(0xFF2A6B48) else Color(0xFF5FA653)
        drawTree(Offset(c.x - 112 * s, c.y + 2 * s), 66 * s, leaf)
        drawTree(Offset(c.x + 116 * s, c.y - 6 * s), 52 * s, leaf)
        drawHouse(Offset(c.x - 58 * s, c.y - 4 * s), 66 * s, Color(0xFF3A6BC8), Color(0xFFDBE4F7), lit = u.night)
        drawHouse(Offset(c.x + 64 * s, c.y + 4 * s), 72 * s, Color(0xFFD64E7A), Color(0xFFF6DBE4), lit = u.night)
        drawHouse(Offset(c.x + 2 * s, c.y + 16 * s), 104 * s, Color(0xFFD95B3E), Color(0xFFF9E6AE), lit = true)
        // Pip on a slow loop above the roofs.
        val a = fly * 2 * PI
        val p = Offset(c.x + (112 * s * cos(a)).toFloat(), c.y - 122 * s + (26 * s * sin(a * 2)).toFloat())
        drawPip(p, 17 * s, flap * 2 - 1, facingLeft = sin(a) > 0)
    }
}

/** The Zuri wordmark under the town picture. [label] is read instead of "Zuri". */
@Composable
fun Wordmark(modifier: Modifier = Modifier, label: String? = null) {
    val u = Zuri.town
    Text(
        "Zuri",
        modifier.semantics {
            heading()
            if (label != null) contentDescription = label
        },
        style = TextStyle(
            fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold, fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-1.5).sp,
            color = u.ink,
        ),
    )
}
