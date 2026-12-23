package app.zuri.android.feature.studio

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Inventory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.RemoveShoppingCart
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.town.TownChip
import app.zuri.android.core.ui.town.glass
import app.zuri.android.core.ui.town.rise
import app.zuri.android.core.ui.town.tiltClickable
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Entity
import app.zuri.android.domain.business.LEAD_STAGES
import app.zuri.android.domain.business.StockMove

private fun dial(ctx: Context, phone: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) }
private fun whatsapp(ctx: Context, phone: String) =
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone.filter { it.isDigit() }))) }
private fun email(ctx: Context, to: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to"))) }

/** Pops back once the item has been deleted. */
@Composable
private fun LeaveWhenGone(gone: Boolean, onBack: () -> Unit) { LaunchedEffect(gone) { if (gone) onBack() } }

// ── Customer / lead ─────────────────────────────────────────────────────────

/**
 * A person in the business: what they're worth, where they are in the pipeline, Zuri's read of how
 * they buy, their deals and what they've bought. From here: open the chat, call, start a deal, edit.
 */
@Composable
fun ContactDetailRoute(
    onBack: () -> Unit, onOpenChat: (String) -> Unit, onOpenDeal: (String) -> Unit,
    onNewDoc: (type: String, contactId: String, name: String, dealId: String?) -> Unit = { _, _, _, _ -> }, onOpenDoc: (String) -> Unit = {},
    vm: ContactDetailViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    LeaveWhenGone(gone, onBack)
    val ctx = LocalContext.current
    val u = Zuri.town
    var editing by remember { mutableStateOf(false) }
    var newDeal by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(false) }
    val likelihood by vm.coach.likelihood.collectAsStateWithLifecycle()
    val move by vm.coach.move.collectAsStateWithLifecycle()
    val follow by vm.coach.follow.collectAsStateWithLifecycle()
    val name = (ui as? Ui.Ready)?.value?.contact?.name
    StudioScreen(name ?: stringResource(R.string.studio_person), null, ui, onBack, { vm.load() }) { v ->
        val c = v.contact
        DetailHero(skinFor(c.id), initialOf(c.name), c.name, listOfNotNull(c.jobTitle, c.company).joinToString(" · ").ifBlank { null }) {
            c.customerStatus?.let { TownChip(it.replaceFirstChar { ch -> ch.uppercase() }, u.brook) }
            c.stage?.let { TownChip(leadStageLabel(it), u.primary) }
        }
        ActionPills(buildList {
            c.conversationId?.let { add(Action(Icons.Rounded.Chat, stringResource(R.string.studio_open_chat)) { onOpenChat(it) }) }
            if (c.conversationId != null) add(Action(Icons.Rounded.AutoAwesome, stringResource(R.string.ai_follow_up), u.brook) { vm.coach.closeFollow(); following = true })
            c.phone?.let { p -> add(Action(Icons.Rounded.Call, stringResource(R.string.studio_call)) { dial(ctx, p) }) }
            add(Action(Icons.Rounded.Description, stringResource(R.string.studio_new_quote), u.marigold) { onNewDoc("quotation", c.id, c.name, null) })
            add(Action(Icons.Rounded.Description, stringResource(R.string.studio_new_invoice), u.marigold) { onNewDoc("invoice", c.id, c.name, null) })
            add(Action(Icons.Rounded.Add, stringResource(R.string.studio_new_deal)) { newDeal = true })
            add(Action(Icons.Rounded.Edit, stringResource(R.string.studio_edit)) { editing = true })
            if (c.customerStatus != "customer") add(Action(Icons.Rounded.Star, stringResource(R.string.studio_make_customer), u.leaf) { vm.edit(Entity.CONTACT, mapOf("customerStatus" to "customer")) })
            c.email?.let { e -> add(Action(Icons.Rounded.Email, stringResource(R.string.studio_email)) { email(ctx, e) }) }
        })
        ProblemLine(problem)
        StatRow {
            StatTile(c.score?.toString() ?: "—", stringResource(R.string.studio_lead_score), u.coral, 0, Modifier.weight(1f))
            StatTile(c.health?.toString() ?: "—", stringResource(R.string.studio_health), u.leaf, 1, Modifier.weight(1f))
            StatTile(moneyShort(v.deals.filter { it.stage != DealStage.LOST }.sumOf { it.valueCents ?: 0 }), stringResource(R.string.studio_in_deals), u.marigold, 2, Modifier.weight(1f))
        }
        NextMoveCard(move, c.conversationId != null, { vm.coach.nextMove() }) { instruction -> vm.coach.closeFollow(); following = true; vm.coach.draft(instruction) }
        likelihood?.let { LikelihoodCard(it) }
        SectionHeader(stringResource(R.string.studio_pipeline_stage))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LEAD_STAGES.forEach { s -> FilterChip(c.stage == s, { if (c.stage != s) vm.edit(Entity.CONTACT, mapOf("pipelineStage" to s)) }, { Text(leadStageLabel(s)) }) }
        }
        TextCard(stringResource(R.string.studio_zuri_read), c.summary)
        TextCard(stringResource(R.string.studio_how_they_buy), c.buying)
        TextCard(stringResource(R.string.studio_pain_points), c.painPoints)
        if (v.deals.isNotEmpty()) {
            SectionHeader(stringResource(R.string.studio_deals))
            v.deals.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).rise(i).glass(RoundedCornerShape(18.dp)).tiltClickable { onOpenDeal(d.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, style = MaterialTheme.typography.titleSmall, color = u.ink)
                        Text(stageLabel(d.stage), style = MaterialTheme.typography.labelSmall, color = stageColor(d.stage))
                    }
                    Text(money(d.valueCents, d.currency), style = MaterialTheme.typography.titleSmall, color = u.ink)
                }
            }
        }
        if (v.docs.isNotEmpty()) {
            SectionHeader(stringResource(R.string.studio_their_docs))
            v.docs.take(8).forEachIndexed { i, doc ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).rise(i).glass(RoundedCornerShape(18.dp)).tiltClickable { onOpenDoc(doc.id) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(listOfNotNull(doc.type.label, doc.number).joinToString(" "), style = MaterialTheme.typography.titleSmall, color = u.ink)
                        Text(doc.status.label, style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                    }
                    Text(money(doc.totalCents, doc.currency), style = MaterialTheme.typography.titleSmall, color = u.ink)
                }
            }
        }
        if (c.products.isNotEmpty()) {
            SectionHeader(stringResource(R.string.studio_their_products))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { c.products.forEach { TownChip(it, u.brook) } }
        }
        InfoCard(listOf(
            stringResource(R.string.f_phone) to c.phone, stringResource(R.string.f_email) to c.email, stringResource(R.string.f_company) to c.company,
            stringResource(R.string.f_job) to c.jobTitle, stringResource(R.string.studio_last_message) to shortDate(c.lastMessageAt),
        ))
        TextCard(stringResource(R.string.f_notes), c.notes)
        Spacer(Modifier.height(24.dp))
        if (editing) CreateSheet(
            stringResource(R.string.studio_edit_person),
            listOf(FormField("name", stringResource(R.string.f_name), required = true), FormField("phoneNumber", stringResource(R.string.f_phone)), FormField("email", stringResource(R.string.f_email)),
                FormField("company", stringResource(R.string.f_company)), FormField("jobTitle", stringResource(R.string.f_job)), FormField("notes", stringResource(R.string.f_notes)),
                FormField("leadScore", stringResource(R.string.studio_lead_score), number = true)),
            busy, { editing = false },
            initial = mapOf("name" to c.name, "phoneNumber" to c.phone.orEmpty(), "email" to c.email.orEmpty(), "company" to c.company.orEmpty(),
                "jobTitle" to c.jobTitle.orEmpty(), "notes" to c.notes.orEmpty(), "leadScore" to (c.score?.toString() ?: "")),
        ) { f, done ->
            vm.edit(Entity.CONTACT, f.mapValues { (k, v) -> if (k == "leadScore") v.toDoubleOrNull()?.toInt()?.coerceIn(0, 100) else v.ifBlank { null } }, done)
        }
        if (newDeal) CreateSheet(
            stringResource(R.string.studio_new_deal),
            listOf(FormField("title", stringResource(R.string.f_title), required = true), FormField("value", stringResource(R.string.f_value), number = true)),
            busy, { newDeal = false },
        ) { f, done -> vm.newDeal(f["title"]!!.trim(), cents(f["value"]), done) }
        if (following) FollowUpSheet(c.name, follow, { vm.coach.draft(it) }, { id, o -> vm.coach.send(id, o) }) { following = false }
    }
}

// ── Supplier ────────────────────────────────────────────────────────────────

@Composable
fun SupplierDetailRoute(onBack: () -> Unit, vm: SupplierDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val orderProblem by vm.orderProblem.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    LeaveWhenGone(gone, onBack)
    val ctx = LocalContext.current
    val u = Zuri.town
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    StudioScreen((ui as? Ui.Ready)?.value?.supplier?.company ?: stringResource(R.string.studio_suppliers), null, ui, onBack, { vm.load() }) { view ->
        val s = view.supplier
        DetailHero(skinFor(s.id), initialOf(s.company), s.company, listOfNotNull(s.contact, s.paymentTerms).joinToString(" · ").ifBlank { null })
        ActionPills(buildList {
            s.phone?.let { p -> add(Action(Icons.Rounded.Call, stringResource(R.string.studio_call)) { dial(ctx, p) }) }
            (s.whatsapp ?: s.phone)?.let { p -> add(Action(Icons.Rounded.Chat, "WhatsApp") { whatsapp(ctx, p) }) }
            s.email?.let { e -> add(Action(Icons.Rounded.Email, stringResource(R.string.studio_email)) { email(ctx, e) }) }
            add(Action(Icons.Rounded.Edit, stringResource(R.string.studio_edit)) { editing = true })
            add(Action(Icons.Rounded.Delete, stringResource(R.string.studio_delete), u.coral) { deleting = true })
        })
        ProblemLine(problem)
        StatRow {
            StatTile(s.reliability?.let { "$it%" } ?: "—", stringResource(R.string.studio_reliability), if ((s.reliability ?: 100) < 80) u.coral else u.leaf, 0, Modifier.weight(1f))
            StatTile(s.deliveryDays?.let { stringResource(R.string.studio_days_n, it) } ?: "—", stringResource(R.string.studio_delivery), u.brook, 1, Modifier.weight(1f))
            StatTile(moneyShort(s.outstandingCents ?: 0), stringResource(R.string.studio_you_owe), u.marigold, 2, Modifier.weight(1f))
        }
        InfoCard(listOf(
            stringResource(R.string.f_contact_person) to s.contact, stringResource(R.string.f_phone) to s.phone, "WhatsApp" to s.whatsapp,
            stringResource(R.string.f_email) to s.email, stringResource(R.string.f_terms) to s.paymentTerms,
            stringResource(R.string.f_min_order) to s.minimumOrder?.let { money((it * 100).toLong()) },
        ))
        TextCard(stringResource(R.string.f_notes), s.notes)
        PurchaseOrders(view.orders, busy, orderProblem, onNew = { ordering = true }, onAdvance = vm::advance)
        Spacer(Modifier.height(24.dp))
        if (ordering) OrderSheet(view.items, view.products, busy, orderProblem, { ordering = false }) { q, now -> vm.order(q, now) { ok -> if (ok) ordering = false } }
        if (editing) CreateSheet(
            stringResource(R.string.studio_edit_supplier),
            listOf(FormField("company", stringResource(R.string.f_company), required = true), FormField("contact", stringResource(R.string.f_contact_person)),
                FormField("phone", stringResource(R.string.f_phone)), FormField("whatsapp", "WhatsApp"), FormField("email", stringResource(R.string.f_email)),
                FormField("paymentTerms", stringResource(R.string.f_terms)), FormField("averageDeliveryTime", stringResource(R.string.f_delivery_days), number = true),
                FormField("reliabilityScore", stringResource(R.string.f_reliability), number = true), FormField("notes", stringResource(R.string.f_notes))),
            busy, { editing = false },
            initial = mapOf("company" to s.company, "contact" to s.contact.orEmpty(), "phone" to s.phone.orEmpty(), "whatsapp" to s.whatsapp.orEmpty(),
                "email" to s.email.orEmpty(), "paymentTerms" to s.paymentTerms.orEmpty(), "averageDeliveryTime" to (s.deliveryDays?.toString() ?: ""),
                "reliabilityScore" to (s.reliability?.toString() ?: ""), "notes" to s.notes.orEmpty()),
        ) { f, done ->
            vm.edit(Entity.SUPPLIER, f.mapValues { (k, v) ->
                when (k) { "averageDeliveryTime" -> v.toDoubleOrNull()?.toInt(); "reliabilityScore" -> v.toDoubleOrNull()?.coerceIn(0.0, 100.0); else -> v.ifBlank { null } }
            }.filterNot { (k, v) -> v == null && k in setOf("averageDeliveryTime", "reliabilityScore") }, done)
        }
        if (deleting) ConfirmDelete(s.company, { vm.delete(Entity.SUPPLIER) }, { deleting = false })
    }
}

// ── Product ─────────────────────────────────────────────────────────────────

@Composable
fun ProductDetailRoute(onBack: () -> Unit, vm: ProductDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    LeaveWhenGone(gone, onBack)
    val u = Zuri.town
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<StockMove?>(null) }
    StudioScreen((ui as? Ui.Ready)?.value?.product?.name ?: stringResource(R.string.studio_catalog), null, ui, onBack, { vm.load() }) { v ->
        val p = v.product
        DetailHero(skinFor(p.id), initialOf(p.name), p.name, listOfNotNull(p.category, p.itemType?.takeIf { it != "product" }).joinToString(" · ").ifBlank { null }) {
            if (p.status != "active") TownChip(p.status.replaceFirstChar { it.uppercase() }, u.inkMuted)
            if (p.low) TownChip(stringResource(R.string.studio_running_low), u.coral)
        }
        ActionPills(buildList {
            if (p.tracksInventory) {
                add(Action(Icons.Rounded.Inventory, stringResource(R.string.move_restock), u.leaf) { moving = StockMove.RESTOCK })
                add(Action(Icons.Rounded.PointOfSale, stringResource(R.string.move_sale)) { moving = StockMove.SALE })
                add(Action(Icons.Rounded.RemoveShoppingCart, stringResource(R.string.move_waste)) { moving = StockMove.WASTE })
            }
            add(Action(Icons.Rounded.Edit, stringResource(R.string.studio_edit)) { editing = true })
            if (p.status == "active") add(Action(Icons.Rounded.Archive, stringResource(R.string.studio_archive)) { vm.edit(Entity.PRODUCT, mapOf("status" to "archived")) })
            else add(Action(Icons.Rounded.Star, stringResource(R.string.studio_make_active), u.leaf) { vm.edit(Entity.PRODUCT, mapOf("status" to "active")) })
            add(Action(Icons.Rounded.Delete, stringResource(R.string.studio_delete), u.coral) { deleting = true })
        })
        ProblemLine(problem)
        StatRow {
            StatTile(money(p.priceCents, p.currency), stringResource(R.string.f_price_plain), u.ink, 0, Modifier.weight(1f))
            StatTile(p.available?.toString() ?: "—", stringResource(R.string.studio_available), if (p.low) u.coral else u.leaf, 1, Modifier.weight(1f))
            StatTile(p.marginPct?.let { "${it.toInt()}%" } ?: "—", stringResource(R.string.studio_margin_plain), u.marigold, 2, Modifier.weight(1f))
        }
        if (p.tracksInventory) InfoCard(listOf(
            stringResource(R.string.studio_in_stock) to p.stock?.toString(), stringResource(R.string.f_minimum) to p.minimum?.toString(),
            stringResource(R.string.studio_incoming_plain) to p.incoming?.takeIf { it > 0 }?.toString(),
        ))
        if (v.history.isNotEmpty()) {
            SectionHeader(stringResource(R.string.studio_stock_history))
            v.history.take(30).forEachIndexed { i, m ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).rise(i).glass(RoundedCornerShape(16.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.type.replace('_', ' ').replaceFirstChar { it.uppercase() } + (m.reason?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = u.ink)
                        Text(listOfNotNull(shortDate(m.at), m.location, m.after?.let { stringResource(R.string.studio_left_n, it) }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                    }
                    Text((if (m.delta > 0) "+" else "") + m.delta, style = MaterialTheme.typography.titleMedium, color = if (m.delta >= 0) u.leaf else u.coral)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        if (editing) CreateSheet(
            stringResource(R.string.studio_edit_product),
            listOf(FormField("name", stringResource(R.string.f_name), required = true), FormField("sellingPrice", stringResource(R.string.f_price), number = true),
                FormField("purchaseCost", stringResource(R.string.f_cost), number = true), FormField("category", stringResource(R.string.f_category)))
                + if (p.tracksInventory) listOf(FormField("minimumStock", stringResource(R.string.f_minimum), number = true)) else emptyList(),
            busy, { editing = false },
            initial = mapOf("name" to p.name, "sellingPrice" to (p.priceCents?.let { (it / 100.0).toString() } ?: ""), "category" to p.category.orEmpty(),
                "minimumStock" to (p.minimum?.toString() ?: "")),
        ) { f, done ->
            vm.edit(Entity.PRODUCT, buildMap {
                put("name", f["name"]!!.trim()); put("category", f["category"]?.ifBlank { null })
                f["sellingPrice"]?.toDoubleOrNull()?.let { put("sellingPrice", it) }
                f["purchaseCost"]?.toDoubleOrNull()?.let { put("purchaseCost", it) }
                f["minimumStock"]?.toDoubleOrNull()?.let { put("minimumStock", it.toInt()) }
            }, done)
        }
        moving?.let { m -> StockSheet(p.name, m, busy, { moving = null }) { qty, reason, done -> vm.move(m, qty, reason, done) } }
        if (deleting) ConfirmDelete(p.name, { vm.delete(Entity.PRODUCT) }, { deleting = false })
    }
}

// ── Deal ────────────────────────────────────────────────────────────────────

@Composable
fun DealDetailRoute(
    onBack: () -> Unit, onOpenContact: (String) -> Unit, onOpenProject: () -> Unit,
    onNewDoc: (type: String, contactId: String, name: String, dealId: String?) -> Unit = { _, _, _, _ -> }, vm: DealDetailViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val u = Zuri.town
    var editing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var following by remember { mutableStateOf(false) }
    val likelihood by vm.coach.likelihood.collectAsStateWithLifecycle()
    val move by vm.coach.move.collectAsStateWithLifecycle()
    val follow by vm.coach.follow.collectAsStateWithLifecycle()
    StudioScreen((ui as? Ui.Ready)?.value?.title ?: stringResource(R.string.studio_deals), null, ui, onBack, { vm.load() }) { d ->
        DetailHero(skinFor(d.contactId ?: d.id), initialOf(d.contactName ?: d.title), d.title, d.contactName) {
            TownChip(stageLabel(d.stage), stageColor(d.stage))
        }
        ActionPills(buildList {
            d.contactId?.let { add(Action(Icons.Rounded.Person, d.contactName ?: stringResource(R.string.studio_person)) { onOpenContact(it) }) }
            if (d.contactId != null) add(Action(Icons.Rounded.AutoAwesome, stringResource(R.string.ai_follow_up), u.brook) { vm.coach.closeFollow(); following = true })
            if (d.contactId != null) {
                add(Action(Icons.Rounded.Description, stringResource(R.string.studio_new_quote), u.marigold) { onNewDoc("quotation", d.contactId!!, d.contactName ?: "", d.id) })
                if (d.stage == DealStage.WON || d.stage == DealStage.NEGOTIATION) add(Action(Icons.Rounded.Description, stringResource(R.string.studio_new_invoice), u.marigold) { onNewDoc("invoice", d.contactId!!, d.contactName ?: "", d.id) })
            }
            add(Action(Icons.Rounded.Edit, stringResource(R.string.studio_edit)) { editing = true })
            if (d.stage != DealStage.WON) add(Action(Icons.Rounded.Star, stringResource(R.string.studio_mark_won), u.leaf) { vm.move(DealStage.WON) })
            if (d.stage == DealStage.WON) add(Action(Icons.Rounded.RocketLaunch, stringResource(R.string.studio_start_project), u.leaf) {
                vm.startProject { p -> note = p ?: "ok" }
            })
        })
        ProblemLine(problem)
        note?.let { n ->
            if (n == "ok") Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).glass(RoundedCornerShape(16.dp)).tiltClickable(onClick = onOpenProject).padding(12.dp)) {
                Text(stringResource(R.string.studio_project_ready), color = u.leaf, style = MaterialTheme.typography.bodyMedium)
            } else ProblemLine(n)
        }
        StatRow {
            StatTile(money(d.valueCents, d.currency), stringResource(R.string.f_value_plain), u.ink, 0, Modifier.weight(1f))
            StatTile(d.probability?.let { "$it%" } ?: "—", stringResource(R.string.studio_probability), u.brook, 1, Modifier.weight(1f))
            StatTile(shortDate(d.expectedClose) ?: "—", stringResource(R.string.studio_close_by), u.marigold, 2, Modifier.weight(1f))
        }
        if (d.contactId != null && d.stage != DealStage.WON && d.stage != DealStage.LOST) {
            NextMoveCard(move, true, { vm.coach.nextMove() }) { instruction -> vm.coach.closeFollow(); following = true; vm.coach.draft(instruction) }
            likelihood?.let { LikelihoodCard(it) }
        }
        SectionHeader(stringResource(R.string.studio_stage))
        StageLadder(d.stage) { vm.move(it) }
        InfoCard(listOf(stringResource(R.string.studio_in_stage_since) to shortDate(d.enteredStageAt)))
        Spacer(Modifier.height(24.dp))
        if (editing) CreateSheet(
            stringResource(R.string.studio_edit_deal),
            listOf(FormField("title", stringResource(R.string.f_title), required = true), FormField("value", stringResource(R.string.f_value), number = true),
                FormField("probability", stringResource(R.string.f_probability), number = true), FormField("expectedCloseDate", stringResource(R.string.f_close_date))),
            busy, { editing = false },
            initial = mapOf("title" to d.title, "value" to (d.valueCents?.let { (it / 100.0).toString() } ?: ""), "probability" to (d.probability?.toString() ?: ""),
                "expectedCloseDate" to d.expectedClose?.take(10).orEmpty()),
        ) { f, done ->
            vm.edit(Entity.DEAL, buildMap {
                put("title", f["title"]!!.trim())
                cents(f["value"])?.let { put("valueCents", it) }
                f["probability"]?.toDoubleOrNull()?.let { put("probability", it.toInt().coerceIn(0, 100)) }
                val date = f["expectedCloseDate"]?.trim().orEmpty()
                put("expectedCloseDate", date.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) })
            }, done)
        }
        if (following) FollowUpSheet(d.contactName ?: d.title, follow, { vm.coach.draft(it) }, { id, o -> vm.coach.send(id, o) }) { following = false }
    }
}

/** The pipeline as steps; the current one lit, earlier ones done. Tap any to move the deal there. */
@Composable
private fun StageLadder(current: DealStage, onMove: (DealStage) -> Unit) {
    val u = Zuri.town
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        DealStage.entries.forEachIndexed { i, s ->
            val here = s == current
            val past = s.ordinal < current.ordinal && current != DealStage.LOST && s != DealStage.LOST
            Text(
                stageLabel(s), style = MaterialTheme.typography.labelLarge,
                color = when { here -> stageColor(s); past -> u.inkSoft; else -> u.inkMuted },
                modifier = Modifier.glass(RoundedCornerShape(14.dp)).tiltClickable { if (!here) onMove(s) }.padding(horizontal = 14.dp, vertical = 10.dp),
            )
            if (i < DealStage.entries.lastIndex) Text("›", color = u.inkMuted, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** Quantity and an optional note for one stock movement. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StockSheet(name: String, move: StockMove, busy: Boolean, onDismiss: () -> Unit, onSubmit: (Int, String?, (Boolean) -> Unit) -> Unit) {
    CreateSheet(
        "$name · " + stringResource(when (move) { StockMove.RESTOCK -> R.string.move_restock; StockMove.SALE -> R.string.move_sale; else -> R.string.move_waste }),
        listOf(FormField("qty", stringResource(R.string.f_quantity), number = true, required = true), FormField("reason", stringResource(R.string.studio_reason))),
        busy, onDismiss, initial = mapOf("qty" to "1"),
    ) { f, done -> val q = f["qty"]?.toDoubleOrNull()?.toInt() ?: 0; if (q <= 0) done(false) else onSubmit(q, f["reason"], done) }
}
