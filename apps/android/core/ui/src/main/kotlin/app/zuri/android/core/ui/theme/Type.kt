package app.zuri.android.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.zuri.android.core.ui.R

private fun variable(res: Int, weight: Int) = Font(
    res, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Display: Space Grotesk (titles, the wordmark, numbers). Body and labels: Jakarta. Both bundled, OFL. */
val Bricolage = FontFamily(variable(R.font.bricolage_variable, 600), variable(R.font.bricolage_variable, 700), variable(R.font.bricolage_variable, 800))
val Jakarta = FontFamily(
    variable(R.font.jakarta_variable, 400), variable(R.font.jakarta_variable, 500), variable(R.font.jakarta_variable, 600),
    variable(R.font.jakarta_variable, 700), variable(R.font.jakarta_variable, 800),
)

internal fun zuriTypography(): Typography {
    val base = Typography()
    fun head(size: Double, weight: Int, line: Int, track: Double = -0.03) = TextStyle(
        fontFamily = Bricolage, fontWeight = FontWeight(weight), fontSize = size.sp,
        lineHeight = line.sp, letterSpacing = track.em,
    )
    fun body(size: Double, weight: Int, line: Double, track: Double = 0.0) = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = track.em,
    )
    return base.copy(
        displayLarge = head(60.0, 800, 62, -0.03),
        displayMedium = head(42.0, 800, 46, -0.025),
        displaySmall = head(36.0, 800, 40, -0.02),
        headlineLarge = head(29.0, 800, 34, -0.02),
        headlineMedium = head(25.0, 700, 30, -0.015),
        headlineSmall = head(22.0, 700, 27, -0.01),
        titleLarge = head(19.0, 700, 24, -0.01),
        titleMedium = body(15.0, 700, 20.0),
        titleSmall = body(14.0, 700, 18.0),
        bodyLarge = body(15.5, 400, 22.5),
        bodyMedium = body(14.0, 400, 20.0),
        bodySmall = body(12.5, 400, 17.0),
        labelLarge = body(14.0, 600, 18.0),
        labelMedium = body(12.0, 600, 16.0),
        labelSmall = body(11.0, 700, 14.0, 0.06),
    )
}
