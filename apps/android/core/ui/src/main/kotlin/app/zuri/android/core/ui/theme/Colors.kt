package app.zuri.android.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colours Material 3 has no slot for: status tones, extra surfaces, and the context tint. */
@Immutable
data class ZuriColors(
    val dark: Boolean,
    val tint: ZuriTint,
    val ctx: Color,
    val ctxWeak: Color,
    val ctxInk: Color,
    val brand: Color,
    val surface2: Color,
    val surface3: Color,
    val muted: Color,
    val faint: Color,
    val line: Color,
    val ok: Color, val okWeak: Color,
    val warn: Color, val warnWeak: Color,
    val bad: Color, val badWeak: Color,
)

/**
 * Zuri's app-wide colours, drawn from the town (Town.kt): [dark] means dusk. Cards are solid paper;
 * the context tint still marks the active workspace.
 */
internal fun zuriColors(dark: Boolean, tint: ZuriTint): ZuriColors {
    val u = if (dark) DuskTown else DayTown
    return if (dark) ZuriColors(
        dark = true, tint = tint, ctx = tint.base, ctxWeak = tint.weakDark, ctxInk = tint.inkDark,
        brand = u.primary, surface2 = Color(0x14FFF6E4), surface3 = Color(0x26FFF6E4),
        muted = u.inkMuted, faint = Color(0xFF7F998E), line = u.outline,
        ok = u.leaf, okWeak = Color(0x2E7BDC8F),
        warn = u.marigold, warnWeak = Color(0x2EFFCC66),
        bad = Color(0xFFFF8F8F), badWeak = Color(0x2EFF8F8F),
    ) else ZuriColors(
        dark = false, tint = tint, ctx = tint.base, ctxWeak = tint.weakLight, ctxInk = tint.inkLight,
        brand = u.primary, surface2 = Color(0xFFF7EEDB), surface3 = Color(0x1F0F2A24),
        muted = u.inkMuted, faint = Color(0xFF76877F), line = u.outline,
        ok = u.leaf, okWeak = Color(0x241A7A46),
        warn = u.marigold, warnWeak = Color(0x33FFB224),
        bad = Color(0xFFB3261E), badWeak = Color(0x1FB3261E),
    )
}

/** Material slots, so stock components (sheets, fields, switches, menus) belong to the town too. */
internal fun materialScheme(c: ZuriColors): ColorScheme {
    val u = if (c.dark) DuskTown else DayTown
    return if (c.dark) darkColorScheme(
        primary = u.primary, onPrimary = Color(0xFF05271D),
        primaryContainer = Color(0xFF205A48), onPrimaryContainer = u.primarySoft,
        secondary = u.brook, onSecondary = u.ground,
        secondaryContainer = Color(0xFF2B5347), onSecondaryContainer = u.ink,
        tertiary = u.sun, onTertiary = MarigoldInk,
        background = u.paper, onBackground = u.ink,
        surface = Color.Transparent, onSurface = u.ink,
        surfaceVariant = c.surface2, onSurfaceVariant = u.inkMuted,
        surfaceContainerLowest = u.ground, surfaceContainerLow = u.cardBottom,
        surfaceContainer = u.card, surfaceContainerHigh = u.cardTop,
        surfaceContainerHighest = u.cardTop,
        outline = c.faint, outlineVariant = u.outline,
        error = c.bad, onError = Color.Black, errorContainer = c.badWeak, onErrorContainer = c.bad,
        inverseSurface = u.ink, inverseOnSurface = u.ground,
        scrim = Color(0xCC06120E),
    ) else lightColorScheme(
        primary = u.primary, onPrimary = Color.White,
        primaryContainer = Color(0xFFD5EFE3), onPrimaryContainer = u.primarySoft,
        secondary = u.brook, onSecondary = Color.White,
        secondaryContainer = Color(0xFFDFF1E6), onSecondaryContainer = u.ink,
        tertiary = u.sun, onTertiary = MarigoldInk,
        background = u.paper, onBackground = u.ink,
        surface = Color.Transparent, onSurface = u.ink,
        surfaceVariant = c.surface2, onSurfaceVariant = u.inkMuted,
        surfaceContainerLowest = Color.White, surfaceContainerLow = u.cardBottom,
        surfaceContainer = u.card, surfaceContainerHigh = u.cardTop,
        surfaceContainerHighest = Color(0xFFF4EAD3),
        outline = c.faint, outlineVariant = u.outline,
        error = c.bad, onError = Color.White, errorContainer = c.badWeak, onErrorContainer = c.bad,
        inverseSurface = u.ink, inverseOnSurface = Color.White,
    )
}

val LocalZuriColors = staticCompositionLocalOf { zuriColors(dark = false, tint = ZuriTint.Teal) }
