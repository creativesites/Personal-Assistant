package app.zuri.android.feature.studio

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.graphicsLayer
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
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import kotlin.math.abs

@Composable
fun DealsRoute(onBack: () -> Unit, onOpen: (String) -> Unit = {}, vm: DealsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    DealsContent(ui, onBack, { vm.load() }, vm::move, onAdd = { adding = true; vm.loadPeople() }, onOpen = onOpen)
    if (adding) {
        var who by remember { mutableStateOf<Pair<String, String>?>(null) }
        var query by remember { mutableStateOf("") }
        CreateSheet(
            stringResource(R.string.studio_new_deal),
            listOf(FormField("title", stringResource(R.string.f_title), required = true), FormField("value", stringResource(R.string.f_value), number = true)),
            busy, { adding = false },
            extra = {
                Text(stringResource(R.string.f_with) + (who?.second?.let { ": $it" } ?: " *"), style = MaterialTheme.typography.labelLarge, color = Zuri.universe.inkMuted, modifier = Modifier.padding(top = 12.dp))
                androidx.compose.material3.OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.f_search_people)) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                people.filter { query.isBlank() || it.second.contains(query, true) }.take(6).forEach { p ->
                    Text(p.second, color = if (who == p) Zuri.universe.ion else Zuri.universe.ink, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().tiltClickable { who = p }.padding(vertical = 10.dp, horizontal = 4.dp))
                }
            },
        ) { v, done -> val w = who; if (w == null) done(false) else vm.create(w.first, v["title"]!!.trim(), cents(v["value"]), DealStage.DISCOVERY, done) }
    }
}

/**
 * The pipeline (M10): one glass column per stage on a curved track (the column in the middle faces
 * you), each with its count and value. Tap a deal to move it; moving to Won tells the server, which
 * records the revenue, reserves the stock and proposes a project, as on the web.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DealsContent(ui: Ui<List<Deal>>, onBack: () -> Unit, onLoad: () -> Unit, onMove: (Deal, DealStage) -> Unit, onAdd: (() -> Unit)? = null, onOpen: (String) -> Unit = {}) {
    val u = Zuri.universe
    var picked by remember { mutableStateOf<Deal?>(null) }
    StudioScreen(stringResource(R.string.studio_deals), stringResource(R.string.studio_deals_s), ui, onBack, onLoad, scroll = false, addLabel = stringResource(R.string.studio_new_deal), onAdd = onAdd) { deals ->
        val open = deals.filter { it.stage != DealStage.WON && it.stage != DealStage.LOST }
        StatRow {
            StatTile(open.size.toString(), stringResource(R.string.studio_open_deals), u.ion, 0, Modifier.weight(1f))
            StatTile(moneyShort(open.sumOf { it.valueCents ?: 0 }), stringResource(R.string.studio_pipeline_value), u.star, 1, Modifier.weight(1f))
            StatTile(moneyShort(open.sumOf { (it.valueCents ?: 0) * (it.probability ?: 50) / 100 }), stringResource(R.string.studio_weighted), u.aurora, 2, Modifier.weight(1f))
        }
        val ls = rememberLazyListState()
        LazyRow(
            state = ls, flingBehavior = rememberSnapFlingBehavior(ls), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            itemsIndexed(DealStage.entries.toList()) { i, stage ->
                val inStage = deals.filter { it.stage == stage }
                Column(
                    Modifier.width(272.dp).fillMaxHeight()
                        .graphicsLayer {
                            val info = ls.layoutInfo
                            val item = info.visibleItemsInfo.firstOrNull { it.index == i }
                            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                            val span = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1).toFloat()
                            val d = item?.let { ((it.offset + it.size / 2f) - mid) / span }?.coerceIn(-1f, 1f) ?: 0f
                            cameraDistance = 16 * density; rotationY = -d * 30f; val s = 1f - abs(d) * 0.08f; scaleX = s; scaleY = s
                        }
                        .glass(RoundedCornerShape(26.dp)).padding(10.dp),
                ) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stageLabel(stage), style = MaterialTheme.typography.titleMedium, color = stageColor(stage), modifier = Modifier.weight(1f))
                        UChip(inStage.size.toString(), stageColor(stage))
                    }
                    Text(money(inStage.sumOf { it.valueCents ?: 0 }), style = MaterialTheme.typography.labelMedium, color = u.inkSoft, modifier = Modifier.padding(horizontal = 6.dp))
                    Spacer(Modifier.height(6.dp))
                    if (inStage.isEmpty()) Text(stringResource(R.string.studio_stage_empty), style = MaterialTheme.typography.bodySmall, color = u.inkMuted, modifier = Modifier.padding(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(inStage, key = { it.id }) { d -> DealCard(d, onLongClick = { picked = d }) { onOpen(d.id) } }
                    }
                }
            }
        }
    }
    picked?.let { d ->
        ModalBottomSheet(onDismissRequest = { picked = null }, containerColor = u.cardBottom) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(d.title, style = MaterialTheme.typography.titleLarge, color = u.ink)
                Text(listOfNotNull(d.contactName, money(d.valueCents, d.currency), d.probability?.let { "$it%" }, shortDate(d.expectedClose)).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.studio_move_to), style = MaterialTheme.typography.labelLarge, color = u.inkMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                    DealStage.entries.filter { it != d.stage }.forEach { s ->
                        Text(
                            stageLabel(s), color = stageColor(s), style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { onMove(d, s); picked = null }.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun DealCard(d: Deal, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().rise(0).deepCard(RoundedCornerShape(20.dp)).tiltClickable(onLongClick = onLongClick, onClick = onClick).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(30.dp, skinFor(d.contactId ?: d.id), label = initialOf(d.contactName ?: d.title))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleSmall, color = u.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                d.contactName?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(money(d.valueCents, d.currency), style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.weight(1f))
            d.probability?.let { UChip("$it%", u.ion) }
        }
        shortDate(d.expectedClose)?.let { Text(stringResource(R.string.studio_closes, it), style = MaterialTheme.typography.labelSmall, color = u.inkMuted) }
    }
}

@Composable
internal fun stageLabel(s: DealStage) = stringResource(
    when (s) {
        DealStage.DISCOVERY -> R.string.stage_discovery; DealStage.QUALIFIED -> R.string.stage_qualified; DealStage.PROPOSAL -> R.string.stage_proposal
        DealStage.NEGOTIATION -> R.string.stage_negotiation; DealStage.WON -> R.string.stage_won; DealStage.LOST -> R.string.stage_lost
    },
)

@Composable
internal fun stageColor(s: DealStage): Color {
    val u = Zuri.universe
    return when (s) {
        DealStage.DISCOVERY -> u.inkSoft; DealStage.QUALIFIED -> u.ion; DealStage.PROPOSAL -> u.nebula
        DealStage.NEGOTIATION -> u.star; DealStage.WON -> u.aurora; DealStage.LOST -> u.ember
    }
}
