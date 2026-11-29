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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

/** True inside the Studio deck: sections drop their own top bar (the deck's tabs replace it). */
val LocalStudioEmbedded = androidx.compose.runtime.staticCompositionLocalOf { false }

/** A search box for a section's list. */
@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, hint: String) {
    androidx.compose.material3.OutlinedTextField(
        query, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text(hint) }, singleLine = true, shape = RoundedCornerShape(18.dp),
        leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Search, null) },
    )
}

/** A detail screen in Studio: top bar, then loading / not connected / failed / content. */
@Composable
internal fun <T> StudioScreen(
    title: String, subtitle: String?, ui: Ui<T>, onBack: () -> Unit, onLoad: () -> Unit, scroll: Boolean = true,
    addLabel: String? = null, onAdd: (() -> Unit)? = null,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    LaunchedEffect(Unit) { onLoad() }
    val embedded = LocalStudioEmbedded.current
    Column(Modifier.fillMaxSize()) {
        if (!embedded) DetailTopBar(title, onBack, subtitle = subtitle)
        if (onAdd != null && addLabel != null && (ui is Ui.Ready)) {
            app.zuri.android.core.ui.universe.GhostButton("+ $addLabel", onAdd, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        }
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
        is Ui.Ready -> {
            ui.cachedAt?.let { at ->
                val t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))
                Text(stringResource(R.string.studio_offline, t), style = MaterialTheme.typography.labelMedium, color = Zuri.universe.star,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(14.dp)).padding(10.dp))
            }
            content(ui.value)
        }
    }
}

/** A field in a [CreateSheet]. [number]: digits (and a decimal point) only. */
data class FormField(val key: String, val label: String, val number: Boolean = false, val required: Boolean = false)

/** A small "New …" form as a bottom sheet; [onSubmit] gets the values and closes it on success. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CreateSheet(
    title: String, fields: List<FormField>, busy: Boolean, onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    initial: Map<String, String> = emptyMap(),
    onSubmit: (Map<String, String>, (Boolean) -> Unit) -> Unit,
) {
    val u = Zuri.universe
    val values = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateMapOf<String, String>().apply { putAll(initial) } }
    var failed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).verticalScroll(rememberScrollState())) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = u.ink)
            fields.forEach { f ->
                androidx.compose.material3.OutlinedTextField(
                    values[f.key].orEmpty(), { v -> values[f.key] = if (f.number) v.filter { it.isDigit() || it == '.' } else v },
                    Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(f.label + if (f.required) " *" else "") }, singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = if (f.number) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal) else androidx.compose.foundation.text.KeyboardOptions.Default,
                )
            }
            extra()
            if (failed) Text(stringResource(R.string.studio_save_failed), color = u.ember, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
            app.zuri.android.core.ui.universe.LaunchButton(
                stringResource(R.string.studio_save), { onSubmit(values.toMap()) { ok -> failed = !ok; if (ok) onDismiss() } }, Modifier.fillMaxWidth(),
                enabled = fields.filter { it.required }.all { !values[it.key].isNullOrBlank() }, loading = busy,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 24.dp))
        }
    }
}

/** "1,250.50" → 125050 cents; blank or invalid → null. */
internal fun cents(s: String?): Long? = s?.replace(",", "")?.toDoubleOrNull()?.let { kotlin.math.round(it * 100).toLong() }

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
