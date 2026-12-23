package app.zuri.android.core.ui.town

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Bricolage
import app.zuri.android.core.ui.theme.FolkSkin

/**
 * A neighbour's badge: a round token in their colour with a solid edge under it, a shine on top and
 * their initials. Also used to hold an icon (empty states, the dock's centre button).
 */
@Composable
fun Face(
    size: Dp, skin: FolkSkin, modifier: Modifier = Modifier, label: String? = null, glow: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) { drawFace(center, this.size.minDimension / 2f, skin, glow) }
        if (label != null) {
            Text(label, color = Color.White, style = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = maxOf(10f, size.value * 0.4f).sp))
        }
        content()
    }
}

/** Draws a badge into any canvas (the village draws many per frame). [glow] adds a sunny halo. */
fun DrawScope.drawFace(c: Offset, r: Float, skin: FolkSkin, glow: Boolean = false, alpha: Float = 1f) {
    if (glow) drawCircle(Brush.radialGradient(listOf(Color(0x80FFCF4D).copy(alpha = 0.5f * alpha), Color.Transparent), c, r * 1.7f), r * 1.7f, c)
    val lift = r * 0.09f
    val face = r - lift
    drawCircle(skin.shadow.copy(alpha = alpha), face, c + Offset(0f, lift))
    val top = c - Offset(0f, lift)
    drawCircle(skin.body.copy(alpha = alpha), face, top)
    drawArc(
        skin.highlight.copy(alpha = 0.75f * alpha), 200f, 80f, false,
        top - Offset(face * 0.74f, face * 0.74f), Size(face * 1.48f, face * 1.48f),
        style = Stroke(face * 0.13f, cap = StrokeCap.Round),
    )
}
