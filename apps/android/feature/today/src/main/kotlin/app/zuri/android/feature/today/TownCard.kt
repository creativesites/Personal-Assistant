package app.zuri.android.feature.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.loop

/**
 * The door into Zuri Town: a little window onto the street, a house lit for each person waiting
 * (up to three), and one button to walk in.
 */
@Composable
internal fun TownCard(waiting: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val u = Zuri.universe
    Column(modifier.fillMaxWidth().deepCard(RoundedCornerShape(28.dp))) {
        val bob by loop(2400, label = "town")
        Canvas(Modifier.fillMaxWidth().height(118.dp).clipToBounds()) { street(waiting, bob) }
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.today_town_title), color = u.ink, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Text(
                if (waiting == 0) stringResource(R.string.today_town_quiet) else pluralStringResource(R.plurals.today_town_waiting, waiting, waiting),
                color = u.inkSoft, fontSize = 14.sp, lineHeight = 20.sp,
            )
            LaunchButton(stringResource(R.string.today_town_open), onOpen, Modifier.fillMaxWidth().padding(top = 10.dp), height = 50.dp)
        }
    }
}

private val Sky = listOf(Color(0xFF7FCBE0), Color(0xFFC9EEDF))
private val Roofs = listOf(Color(0xFFE85D45), Color(0xFF2F7FC1), Color(0xFF8A5BD1), Color(0xFF2E8B63), Color(0xFFD2457F))

private fun DrawScope.street(waiting: Int, bob: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(Sky))
    drawCircle(Color(0xFFFFD166), radius = h * 0.14f, center = Offset(w * 0.88f, h * 0.24f))
    drawCircle(Color(0xFF9BD17F), radius = w * 0.42f, center = Offset(w * 0.18f, h * 0.9f + w * 0.36f))
    drawRect(Color(0xFF86C163), topLeft = Offset(0f, h * 0.80f), size = Size(w, h * 0.20f))
    drawRect(Color(0xFFF1E2C0), topLeft = Offset(0f, h * 0.88f), size = Size(w, h * 0.07f))
    val lit = waiting.coerceAtMost(3)
    listOf(0.07f, 0.25f, 0.43f, 0.61f, 0.79f).forEachIndexed { i, x ->
        // The lit houses are the middle ones, where the eye lands first.
        val isLit = listOf(1, 2, 3).take(lit).contains(i)
        house(w * x, h * 0.82f, w * 0.13f, h * (if (i % 2 == 0) 0.30f else 0.38f), Roofs[i], isLit)
        if (isLit) {
            val lift = kotlin.math.sin(bob * 2 * Math.PI + i).toFloat() * h * 0.025f
            val centre = Offset(w * x + w * 0.065f, h * 0.20f + lift)
            drawCircle(Color.White, radius = h * 0.095f, center = centre)
            drawCircle(Color(0xFFE85D45), radius = h * 0.055f, center = centre)
        }
    }
}

private fun DrawScope.house(left: Float, base: Float, width: Float, wall: Float, roof: Color, lit: Boolean) {
    drawRoundRect(Color(0xFFFBF1DE), Offset(left, base - wall), Size(width, wall), CornerRadius(width * 0.1f))
    val top = Path().apply {
        moveTo(left - width * 0.14f, base - wall)
        lineTo(left + width * 0.5f, base - wall - width * 0.58f)
        lineTo(left + width * 1.14f, base - wall)
        close()
    }
    drawPath(top, roof)
    drawRoundRect(roof, Offset(left + width * 0.38f, base - wall * 0.45f), Size(width * 0.24f, wall * 0.45f), CornerRadius(width * 0.08f))
    val glass = if (lit) Color(0xFFFFC94D) else Color(0xFFA8D8EA)
    drawRoundRect(glass, Offset(left + width * 0.12f, base - wall * 0.78f), Size(width * 0.22f, width * 0.22f), CornerRadius(width * 0.05f))
    drawRoundRect(glass, Offset(left + width * 0.66f, base - wall * 0.78f), Size(width * 0.22f, width * 0.22f), CornerRadius(width * 0.05f))
}
