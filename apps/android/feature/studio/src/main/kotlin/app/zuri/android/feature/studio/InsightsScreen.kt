package app.zuri.android.feature.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.BusinessIntelligence
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Insights
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.cloud.CloudAdvisor
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document
import app.zuri.android.domain.documents.Documents
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Money computed on the phone from the owner's own documents and deals (exact, sourced). */
data class Money(
    val collectedMonthCents: Long, val owedCents: Long, val overdueCents: Long, val overdueCount: Int,
    val openPipelineCents: Long, val weightedCents: Long, val wonMonthCents: Long, val byStage: List<Pair<DealStage, Long>>,
)

data class InsightsView(val bi: Insights?, val money: Money?, val problem: String?)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val bi: BusinessIntelligence, private val docs: Documents, private val studio: BusinessStudio, private val advisor: CloudAdvisor,
) : ViewModel() {
    val ui = MutableStateFlow<Ui<InsightsView>>(Ui.Loading)
    val answer = MutableStateFlow<String?>(null)

    fun load() = viewModelScope.launch {
        val b = async { bi.insights() }
        val d = async { docs.list() }
        val deals = async { studio.deals() }
        val biR = b.await()
        if (biR is Loaded.NotConnected) { ui.value = Ui.NotConnected; return@launch }
        val money = money((d.await() as? Loaded.Ok)?.value, (deals.await() as? Loaded.Ok)?.value)
        val ins = (biR as? Loaded.Ok)?.value
        ui.value = if (ins == null && money == null) Ui.Failed((biR as? Loaded.Failed)?.message ?: "Couldn't load") else Ui.Ready(InsightsView(ins, money, (biR as? Loaded.Failed)?.message), ins?.cachedAt)
    }

    private fun money(docs: List<Document>?, deals: List<Deal>?): Money? {
        if (docs == null && deals == null) return null
        val month = java.time.YearMonth.now().toString()
        val today = LocalDate.now()
        val owed = docs.orEmpty().filter { it.outstanding }
        val overdue = owed.filter { d -> d.dueDate?.let { runCatching { LocalDate.parse(it.take(10)).isBefore(today) }.getOrDefault(false) } == true }
        val open = deals.orEmpty().filter { it.stage != DealStage.WON && it.stage != DealStage.LOST }
        return Money(
            collectedMonthCents = docs.orEmpty().filter { it.type == DocType.INVOICE && it.status == DocStatus.PAID && (it.paidAt ?: "").startsWith(month) }.sumOf { it.totalCents },
            owedCents = owed.sumOf { it.totalCents }, overdueCents = overdue.sumOf { it.totalCents }, overdueCount = overdue.size,
            openPipelineCents = open.sumOf { it.valueCents ?: 0 },
            weightedCents = open.sumOf { (it.valueCents ?: 0) * (it.probability ?: 0) / 100 },
            wonMonthCents = deals.orEmpty().filter { it.stage == DealStage.WON && (it.enteredStageAt ?: "").startsWith(month) }.sumOf { it.valueCents ?: 0 },
            byStage = DealStage.entries.filter { it != DealStage.LOST }.map { s -> s to deals.orEmpty().filter { it.stage == s }.sumOf { it.valueCents ?: 0 } },
        )
    }

    fun ask(question: String, context: String) = viewModelScope.launch {
        answer.value = "…"
        answer.value = advisor.ask("Here are my business numbers:\n$context\n\n$question Answer briefly and practically.", business = true) ?: "Couldn't reach Zuri cloud"
    }
}

private data class Explain(val title: String, val source: String, val context: String)

/**
 * Insights (M12): how the business is doing, from real records only. Every card says where its
 * number comes from ("explain this") and can be asked about.
 */
@Composable
fun InsightsRoute(onOpenContact: (String) -> Unit, vm: InsightsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val u = Zuri.universe
    var explain by remember { mutableStateOf<Explain?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        StudioState(ui, { vm.load() }) { v ->
            v.problem?.let { Text(it, color = u.star, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
            v.bi?.health?.let { h ->
                Card(R.string.bi_health, onExplain = { explain = Explain("Business health", "The server's health roll-up of sales, pipeline, relationships, customer satisfaction, automation and knowledge. A part with no data shows —, not a guess.", "Overall ${h.overall ?: "no data"}; " + h.parts.joinToString { "${it.label} ${it.score ?: "no data"}" }) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing((h.overall ?: 0) / 100f, 92.dp, gradeColor(h.overall)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(h.overall?.toString() ?: "—", style = MaterialTheme.typography.headlineSmall, color = u.ink)
                                Text(grade(h.overall), style = MaterialTheme.typography.labelMedium, color = gradeColor(h.overall))
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { h.parts.forEach { p -> Bar(p.label, p.score) } }
                    }
                }
            }
            v.money?.let { m ->
                Card(R.string.bi_money, onExplain = { explain = Explain("Money", "Computed on this phone from your invoices (paid this month, unpaid, overdue past their due date) and your deals (open value, and value × each deal's probability).", "Collected this month ${money(m.collectedMonthCents)}; owed ${money(m.owedCents)}; overdue ${money(m.overdueCents)} on ${m.overdueCount} invoices; open pipeline ${money(m.openPipelineCents)}; weighted ${money(m.weightedCents)}; won this month ${money(m.wonMonthCents)}") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Big(moneyShort(m.collectedMonthCents), stringResource(R.string.bi_collected), u.aurora, Modifier.weight(1f))
                        Big(moneyShort(m.owedCents), stringResource(R.string.bi_owed), u.star, Modifier.weight(1f))
                        Big(moneyShort(m.overdueCents), stringResource(R.string.bi_overdue, m.overdueCount), if (m.overdueCents > 0) u.ember else u.inkSoft, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Big(moneyShort(m.openPipelineCents), stringResource(R.string.bi_pipeline), u.ion, Modifier.weight(1f))
                        Big(moneyShort(m.weightedCents), stringResource(R.string.bi_likely), u.nebula, Modifier.weight(1f))
                        Big(moneyShort(m.wonMonthCents), stringResource(R.string.bi_won), u.aurora, Modifier.weight(1f))
                    }
                    if (m.byStage.any { it.second > 0 }) {
                        Spacer(Modifier.height(12.dp))
                        val max = m.byStage.maxOf { it.second }.coerceAtLeast(1)
                        m.byStage.forEach { (s, c) -> StageBar(stageLabel(s), c, max, stageColor(s)) }
                    }
                }
            }
            v.bi?.revenue?.takeIf { it.byMonth.isNotEmpty() || it.totalCents > 0 }?.let { r ->
                Card(R.string.bi_revenue, onExplain = { explain = Explain("Revenue by month", "Payments recorded against deals (revenue events), in your currency. Months with no payments are left out.", r.byMonth.joinToString { "${it.month}: ${money(it.cents)} (${it.count})" }) }) {
                    Text(money(r.totalCents), style = MaterialTheme.typography.headlineSmall, color = u.ink)
                    Text(stringResource(R.string.bi_revenue_s, r.deals, r.avgDealCents?.let { money(it) } ?: "—"), style = MaterialTheme.typography.labelMedium, color = u.inkSoft)
                    Spacer(Modifier.height(10.dp))
                    Bars(r.byMonth.takeLast(8).map { it.month.takeLast(5) to it.cents.toFloat() }, u.aurora)
                }
            }
            v.bi?.funnel?.takeIf { it.isNotEmpty() }?.let { f ->
                Card(R.string.bi_funnel, onExplain = { explain = Explain("Deal funnel", "How many deals reached each stage, how long they stay, and how many go on to the next.", f.joinToString { "${it.stage}: ${it.count}, ${it.avgDays?.let { d -> "%.0f days".format(d) } ?: "—"}, ${it.toNextRate?.let { r -> "${(r * 100).toInt()}% move on" } ?: "—"}" }) }) {
                    val max = f.maxOf { it.count }.coerceAtLeast(1)
                    f.forEach { s ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.stage.replace('_', ' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium, color = u.ink, modifier = Modifier.width(96.dp))
                            Box(Modifier.weight(1f).height(18.dp)) { Canvas(Modifier.fillMaxSize()) { drawRoundRect(Brush.horizontalGradient(listOf(u.ion, u.nebula)), size = Size(size.width * s.count / max, size.height), cornerRadius = CornerRadius(8f)) } }
                            Text(" ${s.count}" + (s.toNextRate?.let { " · ${(it * 100).toInt()}%" } ?: ""), style = MaterialTheme.typography.labelMedium, color = u.inkSoft)
                        }
                    }
                }
            }
            if (v.bi?.segments != null || !v.bi?.atRisk.isNullOrEmpty()) {
                Card(R.string.bi_customers, onExplain = { explain = Explain("Customers", "Segments come from relationship health and how recently you've talked; the at-risk list from health and silence. Unknown values show —.", "Segments ${v.bi?.segments}; at risk: " + v.bi?.atRisk.orEmpty().take(8).joinToString { "${it.name} (health ${it.health ?: "?"}, ${it.daysSince ?: "never"} days)" }) }) {
                    v.bi?.segments?.let { s ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            UChip("VIP ${s.vip}", u.star); UChip("Active ${s.active}", u.aurora); UChip("At risk ${s.atRisk}", u.ember); UChip("Quiet ${s.dormant}", u.inkMuted); UChip("New ${s.new}", u.ion)
                        }
                    }
                    v.bi?.atRisk?.take(6)?.forEach { a ->
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp).glass(RoundedCornerShape(14.dp)).tiltClickable { onOpenContact(a.contactId) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.bodyMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(a.health?.let { "health $it" }, a.daysSince?.let { "$it days quiet" } ?: "never talked").joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                            }
                            UChip(a.level, if (a.level == "high") u.ember else u.star)
                        }
                    }
                }
            }
            v.bi?.conversations?.let { c ->
                Card(R.string.bi_conversations, onExplain = { explain = Explain("Conversations", "Messages analysed over the last 30 days: volume per day, mood, what people talk about and what still needs a reply.", "Total ${c.total}, this week ${c.week}, today ${c.today}, need reply ${c.needReply}, sentiment ${c.sentiment}, topics ${c.topics.take(6)}") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Big(c.week.toString(), stringResource(R.string.bi_week), u.ion, Modifier.weight(1f))
                        Big(c.needReply.toString(), stringResource(R.string.bi_need_reply), if (c.needReply > 0) u.star else u.inkSoft, Modifier.weight(1f))
                        Big(c.aiRatePct?.let { "${it.toInt()}%" } ?: "—", stringResource(R.string.bi_ai_rate), u.nebula, Modifier.weight(1f))
                    }
                    if (c.daily.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Bars(c.daily.takeLast(14).map { it.first.takeLast(2) to it.second.toFloat() }, u.ion) }
                    if (c.sentiment.values.sum() > 0) { Spacer(Modifier.height(10.dp)); Sentiment(c.sentiment) }
                    if (c.topics.isNotEmpty()) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { c.topics.take(4).forEach { UChip("${it.first} ${it.second}", u.nebula) } }
                }
            }
            v.bi?.ai?.let { a ->
                Card(R.string.bi_ai, onExplain = { explain = Explain("What AI did for you", "AI replies sent, leads found and follow-ups automated in 30 days. Hours are an estimate at 3 minutes per reply.", "Replies ${a.replies} (${a.repliesDelta} vs before), ~${"%.1f".format(a.hoursEstimate)} h, leads ${a.leadsFound}, follow-ups ${a.followUps}") }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Big(a.replies.toString(), stringResource(R.string.bi_replies), u.ion, Modifier.weight(1f))
                        Big("~" + "%.1f".format(a.hoursEstimate) + "h", stringResource(R.string.bi_hours), u.aurora, Modifier.weight(1f))
                        Big(a.leadsFound.toString(), stringResource(R.string.bi_leads), u.star, Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    explain?.let { e -> ExplainSheet(e, vm) { explain = null; vm.answer.value = null } }
}

@Composable
private fun Card(title: Int, onExplain: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(0).deepCard(RoundedCornerShape(26.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.weight(1f))
            IconButton(onClick = onExplain, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.bi_explain), tint = u.inkMuted, modifier = Modifier.size(18.dp)) }
        }
        content()
    }
}

@Composable
private fun Big(value: String, label: String, color: Color, modifier: Modifier) {
    val u = Zuri.universe
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = u.inkSoft, maxLines = 2)
    }
}

@Composable
private fun Bar(label: String, score: Int?) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = u.inkSoft, modifier = Modifier.width(110.dp), maxLines = 1)
        Box(Modifier.weight(1f).height(6.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                drawRoundRect(u.inkMuted.copy(alpha = 0.2f), cornerRadius = CornerRadius(6f))
                if (score != null) drawRoundRect(gradeColorRaw(score, u), size = Size(size.width * score / 100f, size.height), cornerRadius = CornerRadius(6f))
            }
        }
        Text(" " + (score?.toString() ?: "—"), style = MaterialTheme.typography.labelSmall, color = u.ink)
    }
}

@Composable
private fun StageBar(label: String, cents: Long, max: Long, color: Color) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = u.inkSoft, modifier = Modifier.width(90.dp))
        Box(Modifier.weight(1f).height(10.dp)) { Canvas(Modifier.fillMaxSize()) { drawRoundRect(color, size = Size(size.width * cents / max, size.height), cornerRadius = CornerRadius(8f)) } }
        Text(" " + moneyShort(cents), style = MaterialTheme.typography.labelSmall, color = u.ink)
    }
}

/** Simple vertical bars with labels under them. */
@Composable
private fun Bars(points: List<Pair<String, Float>>, color: Color) {
    val u = Zuri.universe
    val max = (points.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(1f)
    Column {
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val w = size.width / points.size.coerceAtLeast(1)
            points.forEachIndexed { i, (_, v) ->
                val h = size.height * v / max
                drawRoundRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.35f)), startY = size.height - h, endY = size.height),
                    topLeft = Offset(i * w + w * 0.18f, size.height - h), size = Size(w * 0.64f, h), cornerRadius = CornerRadius(6f))
            }
        }
        Row(Modifier.fillMaxWidth()) { points.forEach { (l, _) -> Text(l, style = MaterialTheme.typography.labelSmall, color = u.inkMuted, modifier = Modifier.weight(1f), maxLines = 1) } }
    }
}

/** Positive / neutral / mixed / negative as one bar. */
@Composable
private fun Sentiment(s: Map<String, Int>) {
    val u = Zuri.universe
    val parts = listOf("positive" to u.aurora, "neutral" to u.inkMuted, "mixed" to u.star, "negative" to u.ember).map { (k, c) -> Triple(k, s[k] ?: 0, c) }
    val total = parts.sumOf { it.second }.coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        var x = 0f
        parts.forEach { (_, n, c) -> val w = size.width * n / total; drawRect(c, Offset(x, 0f), Size(w, size.height)); x += w }
    }
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        parts.filter { it.second > 0 }.forEach { (k, n, c) -> Text("$k ${n * 100 / total}%", style = MaterialTheme.typography.labelSmall, color = c) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExplainSheet(e: Explain, vm: InsightsViewModel, onDismiss: () -> Unit) {
    val u = Zuri.universe
    val answer by vm.answer.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(e.title, style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.bi_where_from), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 10.dp))
            Text(e.source, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("What stands out?", "What should I do this week?").forEach { q ->
                    Row(Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { vm.ask(q, "${e.title}: ${e.context}") }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = u.ion, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(q, style = MaterialTheme.typography.labelLarge, color = u.ink)
                    }
                }
            }
            answer?.let { if (it == "…") LoadingOrb(null) else Text(it, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.padding(top = 12.dp)) }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun grade(s: Int?) = when { s == null -> "no data"; s >= 90 -> "A"; s >= 75 -> "B"; s >= 60 -> "C"; s >= 40 -> "D"; else -> "F" }
@Composable private fun gradeColor(s: Int?): Color = gradeColorRaw(s, Zuri.universe)
private fun gradeColorRaw(s: Int?, u: app.zuri.android.core.ui.theme.UniverseColors): Color = when { s == null -> u.inkMuted; s >= 75 -> u.aurora; s >= 50 -> u.star; else -> u.ember }

@Composable private fun stringResource(id: Int, vararg a: Any) = androidx.compose.ui.res.stringResource(id, *a)
