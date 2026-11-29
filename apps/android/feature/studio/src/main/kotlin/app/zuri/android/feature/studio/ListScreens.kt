package app.zuri.android.feature.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.theme.PlanetSkin
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.Customer
import app.zuri.android.domain.business.CustomerTier
import app.zuri.android.domain.business.Product
import app.zuri.android.domain.business.StockMove
import app.zuri.android.domain.business.Supplier
import androidx.compose.ui.graphics.Color

private val Gold = PlanetSkin(Color(0xFFFFF1B8), Color(0xFFF5B83D), Color(0xFF7A4B06))
private val Silver = PlanetSkin(Color(0xFFF4F6FA), Color(0xFFB8C0CC), Color(0xFF4A5260))
private val Bronze = PlanetSkin(Color(0xFFFFD3B0), Color(0xFFC77B45), Color(0xFF5A2E12))

@Composable
fun CustomersRoute(onBack: () -> Unit, onOpen: (String) -> Unit = {}, vm: CustomersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    CustomersContent(ui, onBack, { vm.load() }, onAdd = { adding = true }, onOpen = onOpen)
    if (adding) CreateSheet(
        stringResource(R.string.studio_new_customer),
        listOf(FormField("name", stringResource(R.string.f_name), required = true), FormField("phone", stringResource(R.string.f_phone)), FormField("company", stringResource(R.string.f_company))),
        busy, { adding = false },
    ) { v, done -> vm.create(v["name"]!!.trim(), v["phone"], v["company"], done) }
}

/** Customers ranked by lifetime value; their planet is their tier (gold, silver, bronze). */
@Composable
fun CustomersContent(ui: Ui<List<Customer>>, onBack: () -> Unit, onLoad: () -> Unit, onAdd: (() -> Unit)? = null, onOpen: (String) -> Unit = {}) {
    val u = Zuri.universe
    var query by remember { mutableStateOf("") }
    StudioScreen(stringResource(R.string.studio_customers), stringResource(R.string.studio_customers_s), ui, onBack, onLoad, addLabel = stringResource(R.string.studio_new_customer), onAdd = onAdd) { list ->
        StatRow {
            StatTile(list.size.toString(), stringResource(R.string.studio_customers), u.ion, 0, Modifier.weight(1f))
            StatTile(moneyShort(list.sumOf { it.lifetimeValueCents }), stringResource(R.string.studio_lifetime), u.aurora, 1, Modifier.weight(1f))
            StatTile(moneyShort(list.sumOf { it.outstandingCents }), stringResource(R.string.studio_owed), u.star, 2, Modifier.weight(1f))
        }
        if (list.size > 6) SearchField(query, { query = it }, stringResource(R.string.studio_search_customers))
        if (list.isEmpty()) Text(stringResource(R.string.studio_customers_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
        list.filter { query.isBlank() || it.name.contains(query, true) || it.company?.contains(query, true) == true }.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(22.dp)).tiltClickable { onOpen(c.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Orb(44.dp, when (c.tier) { CustomerTier.GOLD -> Gold; CustomerTier.SILVER -> Silver; CustomerTier.BRONZE -> Bronze }, label = initialOf(c.name), glow = c.tier == CustomerTier.GOLD)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(c.company, stringResource(R.string.studio_purchases_n, c.purchases), shortDate(c.lastPurchase)).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1)
                    if (c.atRisk || c.outstandingCents > 0) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (c.atRisk) UChip(stringResource(R.string.studio_at_risk), u.ember)
                        if (c.outstandingCents > 0) UChip(stringResource(R.string.studio_owes, money(c.outstandingCents)), u.star)
                    }
                }
                Text(moneyShort(c.lifetimeValueCents), style = MaterialTheme.typography.titleMedium, color = u.aurora)
            }
        }
    }
}

@Composable
fun CatalogRoute(onBack: () -> Unit, onOpen: (String) -> Unit = {}, vm: CatalogViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    CatalogContent(ui, busy, onBack, { vm.load() }, vm::move, onAdd = { adding = true }, onOpen = onOpen)
    if (adding) {
        var service by remember { mutableStateOf(false) }
        CreateSheet(
            stringResource(R.string.studio_new_product),
            listOf(FormField("name", stringResource(R.string.f_name), required = true), FormField("price", stringResource(R.string.f_price), number = true))
                + if (service) emptyList() else listOf(FormField("stock", stringResource(R.string.f_stock), number = true), FormField("min", stringResource(R.string.f_minimum), number = true)),
            busy, { adding = false },
            extra = {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!service, { service = false }, { Text(stringResource(R.string.f_product)) })
                    FilterChip(service, { service = true }, { Text(stringResource(R.string.f_service)) })
                }
            },
        ) { v, done -> vm.create(v["name"]!!.trim(), cents(v["price"]), service, v["stock"]?.toDoubleOrNull()?.toInt(), v["min"]?.toDoubleOrNull()?.toInt(), done) }
    }
}

/**
 * Catalog and stock: every product with a stock bar (ember when at or below its minimum). Tap a
 * stocked product to record a restock, a sale or a write-off; the server keeps the ledger, so levels
 * are never typed over.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogContent(ui: Ui<List<Product>>, busy: Boolean, onBack: () -> Unit, onLoad: () -> Unit, onMove: (Product, StockMove, Int, String?, (Boolean) -> Unit) -> Unit, onAdd: (() -> Unit)? = null, onOpen: (String) -> Unit = {}) {
    val u = Zuri.universe
    var picked by remember { mutableStateOf<Product?>(null) }
    var lowOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    StudioScreen(stringResource(R.string.studio_catalog), stringResource(R.string.studio_catalog_s), ui, onBack, onLoad, addLabel = stringResource(R.string.studio_new_product), onAdd = onAdd) { all ->
        if (all.size > 6) SearchField(query, { query = it }, stringResource(R.string.studio_search_catalog))
        val list = all.filter { it.status == "active" || it.status == "secondary" }.let { if (lowOnly) it.filter(Product::low) else it }
            .filter { query.isBlank() || it.name.contains(query, true) || it.category?.contains(query, true) == true }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!lowOnly, { lowOnly = false }, { Text(stringResource(R.string.studio_all_n, all.size)) })
            FilterChip(lowOnly, { lowOnly = true }, { Text(stringResource(R.string.studio_low_n, all.count(Product::low))) })
        }
        if (list.isEmpty()) Text(stringResource(R.string.studio_catalog_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
        list.forEachIndexed { i, p ->
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(22.dp))
                    .tiltClickable(onLongClick = if (p.tracksInventory) ({ picked = p }) else null) { onOpen(p.id) }.padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Orb(36.dp, skinFor(p.id), label = initialOf(p.name))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(p.category, p.itemType?.takeIf { it != "product" }, p.marginPct?.let { stringResource(R.string.studio_margin, it.toInt()) }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted, maxLines = 1)
                    }
                    Text(money(p.priceCents, p.currency), style = MaterialTheme.typography.titleSmall, color = u.ink)
                }
                val avail = p.available
                if (p.tracksInventory && avail != null) {
                    Spacer(Modifier.height(8.dp))
                    StockBar(p)
                    Text(
                        stringResource(R.string.studio_stock_line, avail, p.minimum ?: 0) + (p.incoming?.takeIf { it > 0 }?.let { " · " + stringResource(R.string.studio_incoming, it) } ?: ""),
                        style = MaterialTheme.typography.labelSmall, color = if (p.low) u.ember else u.inkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    picked?.let { p ->
        ModalBottomSheet(onDismissRequest = { picked = null }, containerColor = u.cardBottom) {
            var move by remember { mutableStateOf(StockMove.RESTOCK) }
            var qty by remember { mutableIntStateOf(1) }
            var reason by remember { mutableStateOf("") }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleLarge, color = u.ink)
                Text(stringResource(R.string.studio_stock_line, p.available ?: 0, p.minimum ?: 0), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(StockMove.RESTOCK to R.string.move_restock, StockMove.SALE to R.string.move_sale, StockMove.WASTE to R.string.move_waste).forEach { (m, l) ->
                        FilterChip(move == m, { move = m }, { Text(stringResource(l)) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (qty > 1) qty-- }) { Icon(Icons.Rounded.Remove, null, tint = u.ink) }
                    Text(qty.toString(), style = MaterialTheme.typography.headlineMedium, color = u.ink, modifier = Modifier.padding(horizontal = 16.dp))
                    IconButton(onClick = { qty++ }) { Icon(Icons.Rounded.Add, null, tint = u.ink) }
                }
                OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.studio_reason)) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                Spacer(Modifier.height(12.dp))
                LaunchButton(stringResource(R.string.studio_record), { onMove(p, move, qty, reason) { ok -> if (ok) picked = null } }, Modifier.fillMaxWidth(), loading = busy)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StockBar(p: Product) {
    val u = Zuri.universe
    val cap = maxOf(p.available ?: 0, (p.minimum ?: 0) * 3, 1)
    val f = ((p.available ?: 0).toFloat() / cap).coerceIn(0f, 1f)
    val minF = ((p.minimum ?: 0).toFloat() / cap).coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(u.inkMuted.copy(alpha = 0.2f), cornerRadius = r)
        drawRoundRect(Brush.horizontalGradient(if (p.low) listOf(u.ember, u.star) else listOf(u.ion, u.aurora)), size = size.copy(width = size.width * f), cornerRadius = r)
        if (minF > 0) drawLine(u.ink.copy(alpha = 0.6f), androidx.compose.ui.geometry.Offset(size.width * minF, 0f), androidx.compose.ui.geometry.Offset(size.width * minF, size.height), 2f)
    }
}

@Composable
fun SuppliersRoute(onBack: () -> Unit, onOpen: (String) -> Unit = {}, vm: SuppliersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    SuppliersContent(ui, onBack, { vm.load() }, onAdd = { adding = true }, onOpen = onOpen)
    if (adding) CreateSheet(
        stringResource(R.string.studio_new_supplier),
        listOf(FormField("company", stringResource(R.string.f_company), required = true), FormField("phone", stringResource(R.string.f_phone))),
        busy, { adding = false },
    ) { v, done -> vm.create(v["company"]!!.trim(), v["phone"], done) }
}

@Composable
fun SuppliersContent(ui: Ui<List<Supplier>>, onBack: () -> Unit, onLoad: () -> Unit, onAdd: (() -> Unit)? = null, onOpen: (String) -> Unit = {}) {
    val u = Zuri.universe
    StudioScreen(stringResource(R.string.studio_suppliers), stringResource(R.string.studio_suppliers_s), ui, onBack, onLoad, addLabel = stringResource(R.string.studio_new_supplier), onAdd = onAdd) { list ->
        if (list.isEmpty()) Text(stringResource(R.string.studio_suppliers_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
        list.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(22.dp)).tiltClickable { onOpen(s.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Orb(40.dp, skinFor(s.id), label = initialOf(s.company))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.company, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(s.contact, s.phone, s.paymentTerms).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        s.reliability?.let { UChip(stringResource(R.string.studio_reliable, it), if (it < 80) u.ember else u.aurora) }
                        s.deliveryDays?.let { UChip(stringResource(R.string.studio_delivery_days, it), if (it > 14) u.star else u.ion) }
                    }
                }
                s.outstandingCents?.takeIf { it > 0 }?.let { Text(moneyShort(it), style = MaterialTheme.typography.titleSmall, color = u.star) }
            }
        }
    }
}
