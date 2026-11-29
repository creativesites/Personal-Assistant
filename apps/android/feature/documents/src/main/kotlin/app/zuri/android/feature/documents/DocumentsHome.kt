package app.zuri.android.feature.documents

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.Eyebrow
import app.zuri.android.core.ui.universe.GhostButton
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.ScreenTitle
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.loop
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.documents.DocGroup
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document

/**
 * Documents home (M11). [onBack] null = the Documents tab of a business workspace; otherwise a
 * detail screen reached from More.
 */
@Composable
fun DocumentsHomeRoute(onOpen: (String) -> Unit, onNew: (DocType) -> Unit, onBack: (() -> Unit)? = null, onCompanies: () -> Unit = {}, vm: DocumentsHomeViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    var drafting by remember { mutableStateOf(false) }
    DocumentsHomeContent(ui, onOpen, { drafting = true; vm.loadPeople() }, { onNew(DocType.QUOTATION) }, onBack, { vm.load() }, onCompanies)
    if (drafting) AiDraftSheet(people, busy, { drafting = false }) { type, who, text, done ->
        vm.draft(type, who, text) { r -> r.onSuccess { id -> drafting = false; onOpen(id) }; done(r.exceptionOrNull()?.message) }
    }
}

private enum class Filter(val label: Int) { ALL(R.string.docs_all), QUOTES(R.string.docs_quotes), INVOICES(R.string.docs_invoices), RECEIPTS(R.string.docs_receipts), AGREEMENTS(R.string.docs_agreements), DRAFTS(R.string.docs_drafts) }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DocumentsHomeContent(ui: DocsUi<List<Document>>, onOpen: (String) -> Unit, onAi: () -> Unit, onNew: () -> Unit, onBack: (() -> Unit)?, onRetry: () -> Unit, onCompanies: () -> Unit = {}) {
    val u = Zuri.universe
    var filter by remember { mutableStateOf(Filter.ALL) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        if (onBack != null) DetailTopBar(stringResource(R.string.docs_title), onBack, subtitle = stringResource(R.string.docs_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            if (onBack == null) Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Eyebrow(stringResource(R.string.docs_subtitle)); ScreenTitle(stringResource(R.string.docs_title))
            }
            DocsState(ui, onRetry) { docs ->
                MoneyFlow(docs)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LaunchButton(stringResource(R.string.docs_draft_ai), onAi, Modifier.weight(1.4f), height = 52.dp,
                        icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)) })
                    GhostButton(stringResource(R.string.docs_new), onNew, Modifier.weight(1f))
                }
                Text(stringResource(R.string.co_manage) + " ›", style = MaterialTheme.typography.labelLarge, color = u.ion,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp).tiltClickable(onClick = onCompanies).padding(vertical = 6.dp))
                val needs = needsYou(docs)
                if (needs.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.docs_needs_you))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        needs.take(8).forEach { (d, why) ->
                            Column(Modifier.width(220.dp).deepCard(RoundedCornerShape(22.dp)).tiltClickable { onOpen(d.id) }.padding(14.dp)) {
                                Pill(why, if (d.outstanding) u.star else u.ion)
                                Text(d.clientName ?: d.title, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                Text(listOfNotNull(d.number, d.type.label).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                                Text(docMoney(d.totalCents, d.currency), style = MaterialTheme.typography.titleLarge, color = u.ink, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                SectionTitle(stringResource(R.string.docs_all_documents, docs.size))
                if (docs.size > 6) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    placeholder = { Text(stringResource(R.string.docs_search)) }, singleLine = true, shape = RoundedCornerShape(18.dp), leadingIcon = { Icon(Icons.Rounded.Search, null) })
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Filter.entries.forEach { f -> FilterChip(filter == f, { filter = f }, { Text(stringResource(f.label)) }) }
                }
                val shown = docs.filter { d ->
                    when (filter) {
                        Filter.ALL -> d.status != DocStatus.ARCHIVED
                        Filter.QUOTES -> d.type.group == DocGroup.QUOTES; Filter.INVOICES -> d.type.group == DocGroup.INVOICES
                        Filter.RECEIPTS -> d.type.group == DocGroup.RECEIPTS; Filter.AGREEMENTS -> d.type.group == DocGroup.AGREEMENTS
                        Filter.DRAFTS -> d.status == DocStatus.DRAFT
                    }
                }.filter { d -> query.isBlank() || listOfNotNull(d.clientName, d.number, d.title).any { it.contains(query, true) } }
                if (shown.isEmpty()) Text(stringResource(if (docs.isEmpty()) R.string.docs_none else R.string.docs_none_here), color = u.inkSoft, modifier = Modifier.padding(20.dp))
                shown.forEachIndexed { i, d -> DocRow(d, i) { onOpen(d.id) } }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** Quotes open → invoices owed → paid this month, with value flowing between them. */
@Composable
private fun MoneyFlow(docs: List<Document>) {
    val u = Zuri.universe
    val month = java.time.YearMonth.now().toString()
    val quotes = docs.filter { it.type == DocType.QUOTATION && it.status in setOf(DocStatus.DRAFT, DocStatus.GENERATED, DocStatus.SENT, DocStatus.VIEWED) }
    val owed = docs.filter { it.outstanding }
    val paid = docs.filter { it.type == DocType.INVOICE && it.status == DocStatus.PAID && (it.paidAt ?: "").startsWith(month) }
    val flow by loop(2600, label = "flow")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(0).glass(RoundedCornerShape(26.dp)).padding(14.dp)) {
        Text(stringResource(R.string.docs_money_flow), style = MaterialTheme.typography.labelLarge, color = u.inkMuted)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowStop(stringResource(R.string.docs_open_quotes), quotes.size, quotes.sumOf { it.totalCents }, u.ion, Modifier.weight(1f))
            FlowArrow(flow, u.ion, u.star)
            FlowStop(stringResource(R.string.docs_owed), owed.size, owed.sumOf { it.totalCents }, u.star, Modifier.weight(1f))
            FlowArrow((flow + 0.5f) % 1f, u.star, u.aurora)
            FlowStop(stringResource(R.string.docs_paid_month), paid.size, paid.sumOf { it.totalCents }, u.aurora, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FlowStop(label: String, count: Int, cents: Long, color: Color, modifier: Modifier) {
    val u = Zuri.universe
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(docMoneyShort(cents), style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = u.inkSoft, maxLines = 1)
        Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
    }
}

/** Three glowing dots running from one stop to the next. */
@Composable
private fun FlowArrow(p: Float, from: Color, to: Color) {
    Canvas(Modifier.width(26.dp).height(14.dp)) {
        val y = size.height / 2
        drawLine(from.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
        repeat(3) { i ->
            val t = (p + i / 3f) % 1f
            drawCircle(androidx.compose.ui.graphics.lerp(from, to, t).copy(alpha = 1f - t * 0.5f), 2.5.dp.toPx(), Offset(size.width * t, y))
        }
    }
}

/** What wants the owner's attention, most money first. */
private fun needsYou(docs: List<Document>): List<Pair<Document, String>> {
    val now = java.time.LocalDate.now()
    fun overdue(d: Document) = d.dueDate?.let { runCatching { java.time.LocalDate.parse(it.take(10)).isBefore(now) }.getOrDefault(false) } ?: false
    return docs.mapNotNull { d ->
        when {
            d.outstanding && overdue(d) -> d to "Overdue"
            d.type == DocType.INVOICE && d.status == DocStatus.VIEWED -> d to "Viewed, not paid"
            d.type == DocType.QUOTATION && d.status == DocStatus.VIEWED -> d to "They opened it"
            d.status == DocStatus.DRAFT -> d to "Draft, not sent"
            d.status == DocStatus.GENERATED -> d to "Ready to send"
            else -> null
        }
    }.sortedByDescending { it.first.totalCents }
}

@Composable
internal fun DocRow(d: Document, index: Int, onClick: () -> Unit) {
    val u = Zuri.universe
    val c = typeColor(d.type)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(index).glass(RoundedCornerShape(20.dp)).tiltClickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(42.dp).deepCard(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(typeIcon(d.type), null, tint = c)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.clientName ?: d.title, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                d.number?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted, fontFamily = FontFamily.Monospace) }
                Text("  " + d.type.label, style = MaterialTheme.typography.labelSmall, color = c)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (d.type.priced || d.totalCents > 0) Text(docMoney(d.totalCents, d.currency), style = MaterialTheme.typography.titleSmall, color = u.ink)
            Pill(d.status.label, statusColor(d.status))
        }
    }
}

/** "Draft with Zuri": pick the kind and the person, say what it's for in a sentence. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AiDraftSheet(people: List<Pair<String, String>>, busy: Boolean, onDismiss: () -> Unit, onDraft: (DocType, String, String, (String?) -> Unit) -> Unit) {
    val u = Zuri.universe
    var type by remember { mutableStateOf(DocType.QUOTATION) }
    var who by remember { mutableStateOf<Pair<String, String>?>(null) }
    var query by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.docs_draft_ai), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.docs_draft_ai_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DocType.QUOTATION, DocType.INVOICE, DocType.PROPOSAL, DocType.RECEIPT, DocType.CONTRACT, DocType.SERVICE_AGREEMENT, DocType.DELIVERY_NOTE)
                    .forEach { t -> FilterChip(type == t, { type = t }, { Text(t.label) }) }
            }
            Text(stringResource(R.string.docs_for) + (who?.let { ": ${it.second}" } ?: ""), style = MaterialTheme.typography.labelLarge, color = if (who == null) u.inkMuted else u.ion)
            if (who == null) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.docs_search_people)) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                people.filter { query.isBlank() || it.second.contains(query, true) }.take(5).forEach { p ->
                    Text(p.second, color = u.ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().tiltClickable { who = p }.padding(vertical = 10.dp, horizontal = 4.dp))
                }
            } else Text(stringResource(R.string.docs_change), color = u.ion, style = MaterialTheme.typography.labelLarge, modifier = Modifier.tiltClickable { who = null }.padding(vertical = 6.dp))
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 10.dp).height(120.dp),
                placeholder = { Text(stringResource(if (type.priced) R.string.docs_ai_hint_priced else R.string.docs_ai_hint_text)) }, shape = RoundedCornerShape(16.dp))
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                examples(type).forEach { e -> Text(e, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, modifier = Modifier.glass(RoundedCornerShape(12.dp)).tiltClickable { text = e }.padding(horizontal = 10.dp, vertical = 8.dp)) }
            }
            problem?.let { Text(it, color = u.ember, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(14.dp))
            LaunchButton(stringResource(R.string.docs_draft_it), { who?.let { w -> problem = null; onDraft(type, w.first, text) { problem = it } } }, Modifier.fillMaxWidth(),
                enabled = who != null && text.trim().length >= 3, loading = busy, icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)) })
            if (busy) Text(stringResource(R.string.docs_drafting), style = MaterialTheme.typography.labelMedium, color = u.inkSoft, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun examples(t: DocType) = when (t) {
    DocType.QUOTATION -> listOf("10 school uniforms size 8 at K250 each, valid 14 days", "Website redesign: 3 pages, logo refresh, 2 revisions")
    DocType.INVOICE -> listOf("Invoice for the fleet service we did, due in 7 days", "50% deposit on the signage job")
    DocType.PROPOSAL -> listOf("Monthly social media management, K3,500 a month, 3-month minimum")
    DocType.RECEIPT -> listOf("Received K2,000 cash for the logo design")
    DocType.CONTRACT, DocType.SERVICE_AGREEMENT -> listOf("Event photography on 12 Dec, 4 hours, 50% deposit, 30-day delivery")
    else -> listOf("Delivery of 10 uniforms to Lusaka Primary on Friday")
}
