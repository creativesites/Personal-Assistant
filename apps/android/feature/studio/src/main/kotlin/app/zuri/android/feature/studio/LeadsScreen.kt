package app.zuri.android.feature.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.LEAD_STAGES
import app.zuri.android.domain.business.Lead

@Composable
fun LeadsRoute(onBack: () -> Unit, onOpen: (String) -> Unit = {}, vm: LeadsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LeadsContent(ui, onBack, { vm.load() }, vm::move, onOpen)
}

/**
 * Leads, hottest first: each planet wears a ring as full as their lead score, with the stage and
 * whether they're waiting on you. Tap one to move them along the pipeline.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LeadsContent(ui: Ui<List<Lead>>, onBack: () -> Unit, onLoad: () -> Unit, onMove: (String, String?) -> Unit, onOpen: (String) -> Unit = {}) {
    val u = Zuri.universe
    var picked by remember { mutableStateOf<Lead?>(null) }
    var query by remember { mutableStateOf("") }
    StudioScreen(stringResource(R.string.studio_leads), stringResource(R.string.studio_leads_s), ui, onBack, onLoad) { leads ->
        StatRow {
            StatTile(leads.count { (it.score ?: 0) >= 70 }.toString(), stringResource(R.string.studio_hot), u.ember, 0, Modifier.weight(1f))
            StatTile(leads.count { (it.score ?: 0) in 40..69 }.toString(), stringResource(R.string.studio_warm), u.star, 1, Modifier.weight(1f))
            StatTile(leads.count { it.needsReply }.toString(), stringResource(R.string.studio_waiting_reply), u.ion, 2, Modifier.weight(1f))
        }
        if (leads.isEmpty()) Text(stringResource(R.string.studio_leads_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
        if (leads.size > 6) SearchField(query, { query = it }, stringResource(R.string.studio_search_leads))
        leads.filter { query.isBlank() || it.name.contains(query, true) || it.company?.contains(query, true) == true }.take(150).forEachIndexed { i, l ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(22.dp)).tiltClickable(onLongClick = { picked = l }) { onOpen(l.id) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProgressRing((l.score ?: 0) / 100f, 50.dp, scoreColor(l.score)) { Orb(36.dp, skinFor(l.id), label = initialOf(l.name)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.name, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    (l.nextAction ?: l.company)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        l.stage?.let { UChip(leadStageLabel(it), u.nebula) }
                        if (l.needsReply) UChip(stringResource(R.string.studio_waiting_reply), u.ion)
                    }
                }
                l.score?.let { Text(it.toString(), style = MaterialTheme.typography.titleLarge, color = scoreColor(it)) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    picked?.let { l ->
        ModalBottomSheet(onDismissRequest = { picked = null }, containerColor = u.cardBottom) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(l.name, style = MaterialTheme.typography.titleLarge, color = u.ink)
                Text(stringResource(R.string.studio_move_to), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                    LEAD_STAGES.filter { it != l.stage }.forEach { s ->
                        Text(leadStageLabel(s), color = u.ink, style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { onMove(l.id, s); picked = null }.padding(horizontal = 16.dp, vertical = 12.dp))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun scoreColor(score: Int?): Color {
    val u = Zuri.universe
    return when { score == null -> u.inkMuted; score >= 70 -> u.ember; score >= 40 -> u.star; else -> u.ion }
}

internal fun leadStageLabel(s: String) = when (s) {
    "new_lead" -> "New"; "contacted" -> "Contacted"; "qualified" -> "Qualified"; "proposal" -> "Proposal"
    "negotiation" -> "Negotiation"; "won" -> "Won"; "lost" -> "Lost"; else -> s.replace('_', ' ')
}
