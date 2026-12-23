package app.zuri.android.core.ui.town

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri

/** How far the solid edge sits under a card. */
val CardDepth = 4.dp

/** A solid copy of [shape] peeking out [depth] below: what makes town cards and buttons feel chunky. */
fun Modifier.solidEdge(shape: Shape, color: Color, depth: Dp = CardDepth): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(top = depth.toPx()) { drawOutline(outline, color) }
}

/** The town card (the kit's older name for it is "glass"): cream paper with a solid edge. */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp)): Modifier {
    val u = Zuri.town
    return this.solidEdge(shape, u.edge).clip(shape).background(Brush.verticalGradient(listOf(u.card, u.cardShade)), shape).border(1.dp, u.outline, shape)
}

/** The deeper card for drafts, missions and sheets. */
@Composable
fun Modifier.deepCard(shape: Shape = RoundedCornerShape(24.dp)): Modifier {
    val u = Zuri.town
    return this.solidEdge(shape, u.edge, 6.dp).clip(shape).background(Brush.verticalGradient(listOf(u.cardTop, u.cardBottom)), shape).border(1.dp, u.outline, shape)
}

@Composable
fun Glass(modifier: Modifier = Modifier, radius: Dp = 24.dp, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.glass(RoundedCornerShape(radius)), content = content)
}
