package app.zuri.android.feature.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.GhostButton
import app.zuri.android.core.ui.town.LaunchButton
import app.zuri.android.core.ui.town.TownChip
import app.zuri.android.core.ui.town.glass
import app.zuri.android.domain.business.OrderStage
import app.zuri.android.domain.business.Product
import app.zuri.android.domain.business.PurchaseOrder
import app.zuri.android.domain.business.SupplierItem

/** A supplier's orders: draft → ordered (counted as incoming) → received onto the shelf. */
@Composable
internal fun PurchaseOrders(orders: List<PurchaseOrder>, busy: Boolean, problem: String?, onNew: () -> Unit, onAdvance: (PurchaseOrder) -> Unit) {
    val u = Zuri.town
    var receiving by remember { mutableStateOf<PurchaseOrder?>(null) }
    SectionHeader(stringResource(R.string.po_title), action = stringResource(R.string.po_new), onAction = onNew)
    ProblemLine(problem)
    if (orders.isEmpty()) Text(stringResource(R.string.po_none), style = MaterialTheme.typography.bodySmall, color = u.inkMuted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
    orders.forEach { o ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(o.number, style = MaterialTheme.typography.titleSmall, color = u.ink)
                    Text(listOfNotNull(money(o.totalCents, o.currency), shortDate(o.createdAt)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
                }
                TownChip(
                    stringResource(when (o.stage) { OrderStage.DRAFT -> R.string.po_draft; OrderStage.ORDERED -> R.string.po_ordered; OrderStage.RECEIVED -> R.string.po_received; OrderStage.CLOSED -> R.string.po_closed }),
                    when (o.stage) { OrderStage.DRAFT -> u.inkMuted; OrderStage.ORDERED -> u.marigold; OrderStage.RECEIVED -> u.leaf; OrderStage.CLOSED -> u.inkMuted },
                )
            }
            if (o.lines.isNotEmpty()) Text(o.lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = u.inkMuted, modifier = Modifier.padding(top = 6.dp))
            if (o.stage == OrderStage.DRAFT || o.stage == OrderStage.ORDERED) {
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    stringResource(if (o.stage == OrderStage.DRAFT) R.string.po_mark_ordered else R.string.po_mark_received),
                    { if (!busy) { if (o.stage == OrderStage.DRAFT) onAdvance(o) else receiving = o } }, Modifier.fillMaxWidth(),
                )
            }
        }
    }
    receiving?.let { o ->
        AlertDialog(
            onDismissRequest = { receiving = null },
            title = { Text(stringResource(R.string.po_receive_t)) },
            text = { Text((o.lines + "" + stringResource(R.string.po_receive_b)).joinToString("\n")) },
            confirmButton = { TextButton(onClick = { receiving = null; onAdvance(o) }) { Text(stringResource(R.string.po_confirm_receive)) } },
            dismissButton = { TextButton(onClick = { receiving = null }) { Text(stringResource(R.string.po_cancel)) } },
        )
    }
}

/** Pick quantities; what this supplier is known to sell comes first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OrderSheet(
    items: List<SupplierItem>, products: List<Product>, busy: Boolean, problem: String?, onDismiss: () -> Unit,
    onOrder: (Map<String, Int>, Boolean) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Zuri.town.cardBottom) {
        OrderForm(items, products, busy, problem, onOrder)
    }
}

@Composable
internal fun OrderForm(items: List<SupplierItem>, products: List<Product>, busy: Boolean, problem: String?, onOrder: (Map<String, Int>, Boolean) -> Unit) {
    val u = Zuri.town
    val typed = remember { mutableStateMapOf<String, String>() }
    val costs = remember(items) { items.associate { it.productId to it.costCents } }
    val rows = remember(items, products) {
        val known = items.map { it.productId to it.name }
        val rest = products.filter { p -> items.none { it.productId == p.id } }.map { it.id to it.name }
        known + rest
    }
    val quantities = typed.mapValues { it.value.toIntOrNull() ?: 0 }.filterValues { it > 0 }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.po_sheet_t), style = MaterialTheme.typography.titleLarge, color = u.ink)
        Text(stringResource(if (rows.isEmpty()) R.string.po_no_products else R.string.po_sheet_b), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
        rows.forEach { (id, name) ->
            val stock = products.firstOrNull { it.id == id }?.available
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, color = u.ink)
                    val facts = listOfNotNull(costs[id]?.let { stringResource(R.string.po_costs, money(it)) }, stock?.let { stringResource(R.string.po_stock, it) })
                    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = u.inkMuted)
                }
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(
                    typed[id].orEmpty(), { v -> typed[id] = v.filter { it.isDigit() }.take(5) }, Modifier.width(88.dp), singleLine = true,
                    placeholder = { Text(stringResource(R.string.po_qty), color = u.inkMuted) }, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
        // An estimate from saved supplier prices; the server prices the order itself.
        val total = quantities.entries.sumOf { (id, q) -> (costs[id] ?: 0L) * q }
        if (total > 0) Text(
            stringResource(if (quantities.keys.all { costs[it] != null }) R.string.po_total else R.string.po_total_partial, money(total)),
            style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.padding(top = 12.dp),
        )
        problem?.let { Text(it, color = u.coral, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(12.dp))
        LaunchButton(stringResource(R.string.po_place), { onOrder(quantities, true) }, enabled = quantities.isNotEmpty(), loading = busy)
        TextButton(onClick = { onOrder(quantities, false) }, enabled = quantities.isNotEmpty() && !busy) { Text(stringResource(R.string.po_save_draft)) }
        Spacer(Modifier.height(20.dp))
    }
}
