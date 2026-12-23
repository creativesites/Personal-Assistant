package app.zuri.android.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Zuri Town tokens: the app shares the palette of the 3D town (feature/town, ui/style.gd). People
 * are neighbours with houses, a healthy relationship has flowers and a lit window, and cards are
 * chunky paper with a solid edge underneath. Day is the default look; Dusk is the dark theme.
 */
@Immutable
data class TownColors(
    val night: Boolean,
    /** Sky gradient, top to bottom. */
    val sky: List<Color>,
    val ground: Color,
    val paper: Color,
    /** Text: headings, body, labels. */
    val ink: Color,
    val inkSoft: Color,
    val inkMuted: Color,
    /** Emerald: the brand. [primarySoft] is its text form on tinted surfaces. */
    val primary: Color,
    val primarySoft: Color,
    /** Water blue: information. */
    val brook: Color,
    val sun: Color,
    /** Green: healthy, done. */
    val leaf: Color,
    /** Coral: waiting, needs care. */
    val coral: Color,
    /** Marigold, deep enough to read as text. */
    val marigold: Color,
    /** Card fill, its quieter shade, the hairline around it and the solid edge underneath. */
    val card: Color,
    val cardShade: Color,
    val outline: Color,
    val edge: Color,
    /** Sheets and drafts. */
    val cardTop: Color,
    val cardBottom: Color,
    /** Far and near hills behind every screen. */
    val hills: List<Color>,
    /** Dock fill. */
    val chrome: Color,
)

/** Accents for the owner's bubbles and selected pills: emerald, with white text. */
val LaunchGradient = listOf(Color(0xFF0B6B55), Color(0xFF12806A), Color(0xFF14917A))
val OutgoingGradient = listOf(Color(0xFF0B6B55), Color(0xFF127A62))

/** The main call to action is a marigold block with a deeper edge, as in the town. */
val Marigold = Color(0xFFFFB224)
val MarigoldDeep = Color(0xFFC27F00)
val MarigoldInk = Color(0xFF2E1C00)

internal val DuskTown = TownColors(
    night = true,
    sky = listOf(Color(0xFF14233F), Color(0xFF17323D), Color(0xFF11281F)),
    ground = Color(0xFF0E201A), paper = Color(0xFF14302A),
    ink = Color(0xFFFFF6E4), inkSoft = Color(0xFFD9E9DF), inkMuted = Color(0xFFA9C4B8),
    primary = Color(0xFF4CC9A0), primarySoft = Color(0xFFA6EBD2), brook = Color(0xFF86D4F2),
    sun = Color(0xFFFFC24D), leaf = Color(0xFF7BDC8F), coral = Color(0xFFFF9C85), marigold = Color(0xFFFFCC66),
    card = Color(0xFF1D3B34), cardShade = Color(0xFF19342E), outline = Color(0x24FFF6E4), edge = Color(0xFF09150F),
    cardTop = Color(0xFF22443C), cardBottom = Color(0xFF1B3831),
    hills = listOf(Color(0xFF173A2D), Color(0xFF1C462F)),
    chrome = Color(0xFF1B3831),
)

internal val DayTown = TownColors(
    night = false,
    sky = listOf(Color(0xFFC3EBEE), Color(0xFFE8F7EF), Color(0xFFFFF8EA)),
    ground = Color(0xFFFFF8EA), paper = Color(0xFFFFF3DD),
    ink = Color(0xFF0F2A24), inkSoft = Color(0xFF2C463F), inkMuted = Color(0xFF4F665E),
    primary = Color(0xFF0B6B55), primarySoft = Color(0xFF07503F), brook = Color(0xFF0F6C90),
    sun = Color(0xFFFFB224), leaf = Color(0xFF1A7A46), coral = Color(0xFFB93A25), marigold = Color(0xFF8D5800),
    card = Color(0xFFFFFCF4), cardShade = Color(0xFFFFF4E0), outline = Color(0x1C0F2A24), edge = Color(0xFFE3D3B2),
    cardTop = Color(0xFFFFFDF8), cardBottom = Color(0xFFFFF8EA),
    hills = listOf(Color(0xFFC4E5AC), Color(0xFFA6D690)),
    chrome = Color(0xFFFFFCF4),
)

val LocalTown = staticCompositionLocalOf { DuskTown }

/** A neighbour's colours: highlight, body (holds white initials) and the edge underneath. */
@Immutable
data class FolkSkin(val highlight: Color, val body: Color, val shadow: Color)

val FolkSkins = listOf(
    FolkSkin(Color(0xFFFFC9D9), Color(0xFFD64E7A), Color(0xFF9B2D54)), // rose
    FolkSkin(Color(0xFFFFE0AA), Color(0xFFCB7712), Color(0xFF8C5008)), // amber
    FolkSkin(Color(0xFFC1F1E9), Color(0xFF12897B), Color(0xFF08594F)), // teal
    FolkSkin(Color(0xFFD7F2C2), Color(0xFF468C32), Color(0xFF2B5E1C)), // moss
    FolkSkin(Color(0xFFCCDEFF), Color(0xFF3A6BC8), Color(0xFF22447F)), // cobalt
    FolkSkin(Color(0xFFE9D4F7), Color(0xFF8752AF), Color(0xFF57307A)), // plum
    FolkSkin(Color(0xFFFFEDB0), Color(0xFFA98008), Color(0xFF735503)), // ochre
    FolkSkin(Color(0xFFFFD2C6), Color(0xFFD95B3E), Color(0xFF94341F)), // coral
)
val SunSkin = FolkSkin(Color(0xFFFFEBB8), Color(0xFFE79A0C), Color(0xFFA86A00))
val PipSkin = FolkSkin(Color(0xFFCBF4E4), Color(0xFF12806A), Color(0xFF063F32))
val ClearSkin = FolkSkin(Color(0xFFC8F5DA), Color(0xFF2A9A5C), Color(0xFF15613A))

/** Same hash as the mobile app's skinFor, so a person is the same colour everywhere, forever. */
fun skinFor(seed: String): FolkSkin {
    var h = 0
    for (ch in seed) h = h * 31 + ch.code
    return FolkSkins[kotlin.math.abs(h % FolkSkins.size)]
}

fun initialOf(name: String): String = name.trim().removePrefix("+").firstOrNull()?.uppercase() ?: "•"

enum class HealthBand(val label: String) { Thriving("Thriving"), Steady("Steady"), Drifting("Drifting"), Dormant("Dormant") }

/** Health score → band; same thresholds as the web relationship grid. */
fun healthBand(score: Int?): HealthBand = when {
    score == null -> HealthBand.Dormant
    score >= 75 -> HealthBand.Thriving
    score >= 50 -> HealthBand.Steady
    score >= 25 -> HealthBand.Drifting
    else -> HealthBand.Dormant
}

fun TownColors.bandColor(b: HealthBand): Color = when (b) {
    HealthBand.Thriving -> leaf
    HealthBand.Steady -> brook
    HealthBand.Drifting -> coral
    HealthBand.Dormant -> inkMuted
}
