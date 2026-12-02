package app.zuri.android.core.ui.universe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri

/**
 * The Universe header (spec §4): an optional back arrow, an uppercase eyebrow and the big Space
 * Grotesk title, with a status pill or actions on the right. Every hub and detail screen uses it
 * (DetailTopBar delegates here), so screens read as one system. Long titles (a document's or a
 * person's name) step down a size and wrap to two lines.
 */
@Composable
fun UniverseHeader(
    eyebrow: String?,
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val u = Zuri.universe
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(start = if (onBack != null) 4.dp else 20.dp, end = 12.dp, top = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // The arrow sits beside the title's first line, below the eyebrow, however many lines the title takes.
        val hasEyebrow = !eyebrow.isNullOrBlank()
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.padding(top = if (hasEyebrow && title.isNotEmpty()) 14.dp else 0.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel, tint = u.ink)
        }
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp)) {
            if (hasEyebrow) Eyebrow(eyebrow!!)
            if (title.isNotEmpty()) Text(
                title, Modifier.semantics { heading() }, color = u.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = if (title.length <= 16) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineLarge,
            )
        }
        Row(Modifier.align(Alignment.Bottom).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

/** A floating glass tile with a glowing ring around a count: the Today / Memory stat row. */
@Composable
fun StatPlanet(value: Int, label: String, color: Color, index: Int, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val u = Zuri.universe
    val float by loop(5200 + index * 700, pingPong = true, rest = 0.5f, label = "stat$index")
    Column(
        modifier.rise(index).graphicsLayer { translationY = (float - 0.5f) * 5.dp.toPx() }
            .glass(RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.tiltClickable(onClick = onClick) else Modifier)
            .clearAndSetSemantics { contentDescription = "$label: $value" }
            .padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(44.dp)) {
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center, size.minDimension / 2))
                drawCircle(color.copy(alpha = 0.55f), size.minDimension * 0.36f, style = Stroke(1.5.dp.toPx()))
            }
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = u.ink)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
