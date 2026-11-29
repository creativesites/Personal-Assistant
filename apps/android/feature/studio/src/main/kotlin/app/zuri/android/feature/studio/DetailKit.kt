package app.zuri.android.feature.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.PlanetSkin
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable

/** The top of every detail screen: the item's planet, its name and a line or two about it. */
@Composable
internal fun DetailHero(skin: PlanetSkin, initial: String, title: String, subtitle: String?, chips: @Composable () -> Unit = {}) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().padding(16.dp).rise(0).deepCard(RoundedCornerShape(28.dp)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Orb(64.dp, skin, label = initial, glow = true)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = u.ink)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft) }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
        }
    }
}

data class Action(val icon: ImageVector, val label: String, val color: Color? = null, val onClick: () -> Unit)

/** The things you can do with an item, as a row of glass pills you can scroll sideways. */
@Composable
internal fun ActionPills(actions: List<Action>) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { a ->
            Row(
                Modifier.glass(RoundedCornerShape(18.dp)).tiltClickable(onClick = a.onClick).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(a.icon, null, tint = a.color ?: u.ion, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(a.label, style = MaterialTheme.typography.labelLarge, color = a.color ?: u.ink)
            }
        }
    }
}

/** Label-value rows in one glass card; rows with no value are left out. */
@Composable
internal fun InfoCard(rows: List<Pair<String, String?>>) {
    val u = Zuri.universe
    val shown = rows.filter { !it.second.isNullOrBlank() }
    if (shown.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(vertical = 6.dp)) {
        shown.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp)) {
                Text(k, style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.width(120.dp))
                Text(v!!, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A short paragraph in a glass card (notes, Zuri's read of a person). */
@Composable
internal fun TextCard(title: String, body: String?) {
    val u = Zuri.universe
    if (body.isNullOrBlank()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = u.inkMuted)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun ProblemLine(problem: String?) {
    if (problem == null) return
    Text(problem, color = Zuri.universe.ember, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
}

@Composable
internal fun ConfirmDelete(what: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.studio_delete_t, what)) },
        text = { Text(stringResource(R.string.studio_delete_b)) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.studio_delete), color = Zuri.universe.ember) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.studio_cancel)) } },
    )
}
