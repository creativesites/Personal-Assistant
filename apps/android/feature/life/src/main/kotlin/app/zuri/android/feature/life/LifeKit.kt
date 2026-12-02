package app.zuri.android.feature.life

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.zuri.android.core.ui.universe.UniverseHeader

/** Universe header for detail screens: back, eyebrow, big title, optional trailing action. */
@Composable
internal fun LifeHeader(eyebrow: String, title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) =
    UniverseHeader(eyebrow, title, onBack = onBack, backLabel = stringResource(R.string.life_back), trailing = { trailing() })

internal fun dayLabel(millis: Long, today: String, tomorrow: String, yesterday: String): String {
    val zone = java.time.ZoneId.systemDefault()
    val d = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val now = java.time.LocalDate.now(zone)
    return when (d) {
        now -> today
        now.plusDays(1) -> tomorrow
        now.minusDays(1) -> yesterday
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.getDefault()))
    }
}

internal fun clockTime(millis: Long): String =
    java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.getDefault()).format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()))
