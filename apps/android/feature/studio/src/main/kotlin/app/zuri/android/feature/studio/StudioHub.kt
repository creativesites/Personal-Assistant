package app.zuri.android.feature.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.theme.CoreSkin
import app.zuri.android.core.ui.theme.PlanetSkins
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.Eyebrow
import app.zuri.android.core.ui.universe.OrbitBody
import app.zuri.android.core.ui.universe.OrbitRing
import app.zuri.android.core.ui.universe.OrbitSystem
import app.zuri.android.core.ui.universe.ScreenTitle
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable

enum class StudioSection { CUSTOMERS, LEADS, DEALS, PROJECTS, CATALOG, SUPPLIERS }

/**
 * Business Studio home (M10): the business as a small solar system (each section a planet you can
 * tap), the pulse (cash collected, owed to you, stock value), what Zuri proposes, and what it noticed.
 * [onBack] null = shown as a root tab (business workspace); otherwise a detail screen from More.
 */
@Composable
fun StudioHubRoute(
    onOpen: (StudioSection) -> Unit, onBack: (() -> Unit)? = null, footer: @Composable () -> Unit = {}, embedded: Boolean = false,
    onOpenRecord: (app.zuri.android.domain.business.FoundRecord) -> Unit = {}, vm: StudioHubViewModel = hiltViewModel(),
) {
    val answer by vm.answer.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    StudioHubContent(ui, onOpen, onBack, vm::dismissNoticed, vm::dismissBundle, { vm.load() }, footer, busy = busy, onApprove = vm::approve, embedded = embedded,
        ask = { AskBusiness(answer, vm::ask, onOpenRecord, vm::clearAnswer) })
}

@Composable
fun StudioHubContent(
    ui: Ui<Hub>, onOpen: (StudioSection) -> Unit, onBack: (() -> Unit)?, onDismissNoticed: (String) -> Unit = {},
    onDismissBundle: (String) -> Unit = {}, onRetry: () -> Unit = {}, footer: @Composable () -> Unit = {},
    busy: Boolean = false,
    onApprove: (app.zuri.android.domain.business.ActionBundle, Set<Int>, (app.zuri.android.domain.business.BundleResult) -> Unit) -> Unit = { _, _, _ -> },
    embedded: Boolean = false,
    ask: @Composable () -> Unit = {},
) {
    val u = Zuri.universe
    var reviewing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<app.zuri.android.domain.business.ActionBundle?>(null) }
    var result by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    reviewing?.let { b -> BundleSheet(b, busy, { reviewing = null }) { chosen ->
        onApprove(b, chosen) { r -> result = "${r.done} done" + (if (r.failed > 0) " · ${r.failed} failed" else "") + (if (r.skipped > 0) " · ${r.skipped} skipped" else ""); reviewing = null }
    } }
    Column(Modifier.fillMaxSize()) {
        if (onBack != null) DetailTopBar(stringResource(R.string.studio_title), onBack, subtitle = stringResource(R.string.studio_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (onBack == null && !embedded) Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Eyebrow(stringResource(R.string.studio_subtitle))
                ScreenTitle(stringResource(R.string.studio_title))
            }
            BusinessOrbit(onOpen)
            StudioState(ui, onRetry) { hub ->
                hub.brief?.let { BriefCard(it) }
                hub.pulse?.let { p ->
                    StatRow {
                        StatTile(moneyShort(p.cashCollectedCents), stringResource(R.string.studio_collected), u.aurora, 0, Modifier.weight(1f))
                        StatTile(moneyShort(p.outstandingCents), stringResource(R.string.studio_owed), u.star, 1, Modifier.weight(1f))
                        StatTile(moneyShort(p.inventoryValueCents), stringResource(R.string.studio_stock_value), u.ion, 2, Modifier.weight(1f))
                    }
                    if (p.lowStockItems.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.studio_low_stock, p.lowStock), action = stringResource(R.string.studio_open), onAction = { onOpen(StudioSection.CATALOG) })
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            p.lowStockItems.take(3).forEach { UChip("${it.name} · ${it.available}", if (it.available <= 0) u.ember else u.star) }
                        }
                    }
                }
                ask()
                result?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = u.aurora, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
                if (hub.bundles.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.studio_bundles))
                    hub.bundles.forEachIndexed { i, b ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).rise(i).deepCard(RoundedCornerShape(24.dp)).padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.contactName ?: stringResource(R.string.studio_someone), style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.weight(1f))
                                b.confidence?.let { UChip("${(it * 100).toInt()}%", u.ion) }
                            }
                            Text(b.summary, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(vertical = 6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { b.actions.map { it.type }.distinct().take(4).forEach { UChip(actionLabel(it), u.nebula) } }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { reviewing = b }) { Text(stringResource(R.string.studio_review), color = u.ion) }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { onDismissBundle(b.id) }) { Text(stringResource(R.string.studio_dismiss), color = u.inkMuted) }
                            }
                        }
                    }
                }
                SectionHeader(stringResource(R.string.studio_noticed))
                if (hub.noticed.isEmpty()) Text(stringResource(R.string.studio_noticed_none), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                hub.noticed.take(12).forEachIndexed { i, e ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(20.dp)).padding(start = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                UChip(eventLabel(e.type), if (e.type.startsWith("contradiction")) u.ember else u.aurora)
                                Spacer(Modifier.size(6.dp))
                                Text(listOfNotNull(e.contactName, shortDate(e.createdAt)).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted, maxLines = 1)
                            }
                            e.evidence.firstOrNull()?.let { Text("“$it”", style = MaterialTheme.typography.bodyMedium, color = u.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
                        }
                        IconButton(onClick = { onDismissNoticed(e.id) }) { Icon(Icons.Rounded.Close, stringResource(R.string.studio_dismiss), tint = u.inkMuted) }
                    }
                }
            }
            if (!embedded) SectionHeader(stringResource(R.string.studio_sections))
            if (!embedded)
            listOf(
                Triple(StudioSection.CUSTOMERS, Icons.Rounded.Groups, R.string.studio_customers),
                Triple(StudioSection.LEADS, Icons.Rounded.PersonSearch, R.string.studio_leads),
                Triple(StudioSection.DEALS, Icons.Rounded.TrendingUp, R.string.studio_deals),
                Triple(StudioSection.PROJECTS, Icons.Rounded.TaskAlt, R.string.studio_projects),
                Triple(StudioSection.CATALOG, Icons.Rounded.Inventory2, R.string.studio_catalog),
                Triple(StudioSection.SUPPLIERS, Icons.Rounded.LocalShipping, R.string.studio_suppliers),
            ).forEachIndexed { i, (s, icon, label) -> SectionRow(icon, stringResource(label), i) { onOpen(s) } }
            footer()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** The five sections as planets around the business's core; tap a planet to open it. */
@Composable
private fun BusinessOrbit(onOpen: (StudioSection) -> Unit) {
    val u = Zuri.universe
    val names = listOf(
        StudioSection.CUSTOMERS to stringResource(R.string.studio_customers), StudioSection.LEADS to stringResource(R.string.studio_leads),
        StudioSection.DEALS to stringResource(R.string.studio_deals),
        StudioSection.PROJECTS to stringResource(R.string.studio_projects), StudioSection.CATALOG to stringResource(R.string.studio_catalog),
        StudioSection.SUPPLIERS to stringResource(R.string.studio_suppliers),
    )
    val bodies = names.mapIndexed { i, (s, label) ->
        OrbitBody(s.name, PlanetSkins[(i * 2 + 1) % PlanetSkins.size], (34 - i * 2).dp, (if (i % 2 == 0) 112 else 150).dp, i * 60f + (if (i % 2 == 0) 0f else 30f), speed = 1, label = label)
    }
    OrbitSystem(
        bodies = bodies,
        rings = listOf(OrbitRing(112.dp, u.ion.copy(alpha = 0.45f)), OrbitRing(150.dp, u.nebula.copy(alpha = 0.4f), dashed = true)),
        center = CoreSkin, centerSize = 56.dp, centerLabel = "Z", height = 290.dp, tiltDeg = 66f, periodMs = 70_000,
        description = stringResource(R.string.studio_orbit_desc),
        onBody = { key -> StudioSection.entries.firstOrNull { it.name == key }?.let(onOpen) },
    )
}

@Composable
private fun SectionRow(icon: ImageVector, label: String, index: Int, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(index).glass(RoundedCornerShape(20.dp)).tiltClickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = u.ion)
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = u.inkMuted)
    }
}

internal fun actionLabel(type: String) = when (type) {
    "create_deal" -> "Deal"; "reserve_stock" -> "Reserve stock"; "generate_document" -> "Document"; "reminder" -> "Reminder"
    "create_product" -> "New product"; "create_supplier" -> "New supplier"; "create_career_opportunity" -> "Opportunity"
    "start_project" -> "Project"; "advance_deal_stage" -> "Move deal"
    else -> type.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun eventLabel(type: String) = when (type) {
    "payment_posted" -> "Payment"; "low_stock_alert" -> "Low stock"; "thin_margin_alert" -> "Thin margin"; "supplier_flag_alert" -> "Supplier"
    "duplicate_contact_detected" -> "Duplicate"; "unmet_demand_alert" -> "Demand"; "dormant_customer_alert" -> "Quiet customer"
    "invoice_gap" -> "No invoice"; "new_product_detected", "product_detected" -> "New product"; "supplier_detected" -> "New supplier"
    "order_detected", "order_intent" -> "Order"; "project_completed" -> "Project done"; "contact_gone_quiet" -> "Gone quiet"
    else -> if (type.startsWith("contradiction")) "Check this" else type.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** A bundle's steps with a checkbox each; a step can't be picked before the steps it depends on. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BundleSheet(b: app.zuri.android.domain.business.ActionBundle, busy: Boolean, onDismiss: () -> Unit, onApprove: (Set<Int>) -> Unit) {
    val u = Zuri.universe
    var chosen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(b.actions.indices.toSet()) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(b.summary, style = MaterialTheme.typography.titleMedium, color = u.ink)
            Text(stringResource(R.string.studio_review_hint), style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.padding(vertical = 6.dp))
            b.actions.forEachIndexed { i, a ->
                val ready = a.dependsOn.all { it in chosen }
                Row(Modifier.fillMaxWidth().padding(start = if (a.dependsOn.isEmpty()) 0.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = i in chosen && ready, enabled = ready,
                        onCheckedChange = { on ->
                            // Unchecking a step also drops every step that needs it.
                            chosen = if (on) chosen + i else chosen.filterNot { j -> j == i || dependsOnTransitively(b, j, i) }.toSet()
                        },
                    )
                    Text(a.label(), style = MaterialTheme.typography.bodyMedium, color = if (ready) u.ink else u.inkMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
            app.zuri.android.core.ui.universe.LaunchButton(stringResource(R.string.studio_approve_n, chosen.size), { onApprove(chosen) }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty(), loading = busy)
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun dependsOnTransitively(b: app.zuri.android.domain.business.ActionBundle, j: Int, target: Int, seen: MutableSet<Int> = mutableSetOf()): Boolean {
    if (!seen.add(j)) return false
    val deps = b.actions.getOrNull(j)?.dependsOn.orEmpty()
    return target in deps || deps.any { dependsOnTransitively(b, it, target, seen) }
}
