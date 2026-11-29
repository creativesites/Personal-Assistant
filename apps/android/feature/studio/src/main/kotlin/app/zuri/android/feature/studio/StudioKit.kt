package app.zuri.android.feature.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.EmptyState
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import java.text.NumberFormat
import java.util.Locale

/** "K 1,250.00" for kwacha, else "USD 1,250.00"; whole numbers drop the decimals. */
fun money(cents: Long?, currency: String? = "ZMW"): String {
    if (cents == null) return "—"
    val v = cents / 100.0
    val f = NumberFormat.getNumberInstance(Locale.US).apply {
        val whole = cents % 100 == 0L
        minimumFractionDigits = if (whole) 0 else 2; maximumFractionDigits = if (whole) 0 else 2
    }
    val sym = when (currency?.uppercase()) { null, "ZMW", "ZMK" -> "K "; "USD" -> "$"; else -> currency.uppercase() + " " }
    return sym + f.format(v)
}

/** Compact money for tiles: K 12.4k, K 1.2M. */
fun moneyShort(cents: Long?, currency: String? = "ZMW"): String {
    if (cents == null) return "—"
    val v = cents / 100.0
    val sym = when (currency?.uppercase()) { null, "ZMW", "ZMK" -> "K "; "USD" -> "$"; else -> currency.uppercase() + " " }
    return sym + when {
        v >= 1_000_000 -> "%.1fM".format(v / 1_000_000)
        v >= 10_000 -> "%.1fk".format(v / 1_000)
        else -> NumberFormat.getNumberInstance(Locale.US).apply { maximumFractionDigits = 0 }.format(v)
    }
}

/** A detail screen in Studio: top bar, then loading / not connected / failed / content. */
@Composable
internal fun <T> StudioScreen(
    title: String, subtitle: String?, ui: Ui<T>, onBack: () -> Unit, onLoad: () -> Unit, scroll: Boolean = true,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    LaunchedEffect(Unit) { onLoad() }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title, onBack, subtitle = subtitle)
        val body = Modifier.fillMaxWidth().weight(1f).let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
        Column(body) { StudioState(ui, onLoad) { content(it) } }
    }
}

@Composable
internal fun <T> StudioState(ui: Ui<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (ui) {
        Ui.Loading -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.studio_loading)) }
        Ui.NotConnected -> EmptyState(Icons.Rounded.CloudOff, stringResource(R.string.studio_connect_t), stringResource(R.string.studio_connect_b))
        is Ui.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            EmptyState(Icons.Rounded.ErrorOutline, stringResource(R.string.studio_failed_t), ui.message)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.studio_retry)) }
        }
        is Ui.Ready -> content(ui.value)
    }
}

/** A glass stat: the number big, the label under it, tinted by [color]. */
@Composable
internal fun StatTile(value: String, label: String, color: Color, index: Int, modifier: Modifier = Modifier) {
    val u = Zuri.universe
    Column(modifier.rise(index).glass(RoundedCornerShape(22.dp)).padding(horizontal = 12.dp, vertical = 12.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 2)
    }
}

@Composable
internal fun StatRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** "2026-11-30T…" → "Mon 30 Nov"; anything unparseable is shown as it came. */
fun shortDate(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val d = if (iso.length <= 10) java.time.LocalDate.parse(iso) else java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate()
        d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
    }.getOrElse { runCatching { java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) }.getOrDefault(iso.take(10)) }
}
