package app.zuri.android.feature.studio

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.ProjectDetail
import app.zuri.android.domain.business.ProjectStatus
import app.zuri.android.domain.business.ProjectSummary
import kotlinx.coroutines.delay

@Composable
fun ProjectsRoute(onBack: () -> Unit, onOpen: (String) -> Unit, vm: ProjectsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    ProjectsContent(ui, onBack, { vm.load() }, onOpen, onAdd = { adding = true })
    if (adding) CreateSheet(
        stringResource(R.string.studio_new_project),
        listOf(FormField("title", stringResource(R.string.f_title), required = true), FormField("due", stringResource(R.string.f_due))),
        busy, { adding = false },
    ) { v, done -> vm.create(v["title"]!!.trim(), v["due"]?.trim()?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) }, done) }
}

@Composable
fun ProjectsContent(ui: Ui<List<ProjectSummary>>, onBack: () -> Unit, onLoad: () -> Unit, onOpen: (String) -> Unit, onAdd: (() -> Unit)? = null) {
    val u = Zuri.universe
    StudioScreen(stringResource(R.string.studio_projects), stringResource(R.string.studio_projects_s), ui, onBack, onLoad, addLabel = stringResource(R.string.studio_new_project), onAdd = onAdd) { list ->
        if (list.isEmpty()) Text(stringResource(R.string.studio_projects_none), color = u.inkSoft, modifier = Modifier.padding(20.dp))
        val (live, rest) = list.partition { it.status == ProjectStatus.ACTIVE || it.status == ProjectStatus.ON_HOLD }
        (live + rest).forEachIndexed { i, p ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).rise(i).deepCard(RoundedCornerShape(24.dp)).tiltClickable { onOpen(p.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProgressRing(if (p.tasks == 0) 0f else p.doneTasks / p.tasks.toFloat(), 52.dp, if (p.overdueTasks > 0) u.ember else u.aurora) {
                    Text(if (p.tasks == 0) "—" else "${p.doneTasks}/${p.tasks}", style = MaterialTheme.typography.labelMedium, color = u.ink)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.title, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(p.contactName, shortDate(p.dueDate)?.let { stringResource(R.string.studio_due, it) }).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = u.inkSoft)
                    Row(Modifier.padding(top = 4.dp)) {
                        UChip(statusLabel(p.status), if (p.status == ProjectStatus.ACTIVE) u.ion else u.inkMuted)
                        if (p.overdueTasks > 0) { Spacer(Modifier.width(6.dp)); UChip(stringResource(R.string.studio_overdue_n, p.overdueTasks), u.ember) }
                        if (p.unpaidInvoices > 0) { Spacer(Modifier.width(6.dp)); UChip(stringResource(R.string.studio_unpaid_n, p.unpaidInvoices), u.star) }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectRoute(onBack: () -> Unit, vm: ProjectViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    LaunchedEffect(gone) { if (gone) onBack() }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    ProjectContent(ui, busy, onBack, { vm.load() }, vm::toggle, vm::addTask, vm::startTimer, vm::stopTimer, header = { p ->
        ActionPills(buildList {
            add(Action(androidx.compose.material.icons.Icons.Rounded.Edit, stringResource(R.string.studio_edit)) { editing = true })
            ProjectStatus.entries.filter { it != p.summary.status }.forEach { st ->
                add(Action(androidx.compose.material.icons.Icons.Rounded.Flag, statusLabel(st), if (st == ProjectStatus.COMPLETED) Zuri.universe.aurora else null) {
                    vm.edit(app.zuri.android.domain.business.Entity.PROJECT, mapOf("status" to st.name.lowercase()))
                })
            }
            add(Action(androidx.compose.material.icons.Icons.Rounded.Delete, stringResource(R.string.studio_delete), Zuri.universe.ember) { deleting = true })
        })
        ProblemLine(problem)
        if (editing) CreateSheet(
            stringResource(R.string.studio_edit_project),
            listOf(FormField("title", stringResource(R.string.f_title), required = true), FormField("dueDate", stringResource(R.string.f_due)),
                FormField("budget", stringResource(R.string.f_budget), number = true)),
            busy, { editing = false },
            initial = mapOf("title" to p.summary.title, "dueDate" to p.summary.dueDate?.take(10).orEmpty(), "budget" to (p.summary.budgetCents?.let { (it / 100.0).toString() } ?: "")),
        ) { f, done ->
            vm.edit(app.zuri.android.domain.business.Entity.PROJECT, buildMap {
                put("title", f["title"]!!.trim())
                put("dueDate", f["dueDate"]?.trim()?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) })
                cents(f["budget"])?.let { put("estimatedBudgetCents", it) }
            }, done)
        }
        if (deleting) ConfirmDelete(p.summary.title, { vm.delete(app.zuri.android.domain.business.Entity.PROJECT) }, { deleting = false })
    })
}

/** One project: progress, a native timer (one running per project, as on the server), tasks, milestones and money. */
@Composable
fun ProjectContent(
    ui: Ui<ProjectDetail>, busy: Boolean, onBack: () -> Unit, onLoad: () -> Unit,
    onToggle: (String, Boolean) -> Unit, onAdd: (String) -> Unit, onStart: () -> Unit, onStop: (String) -> Unit,
    header: @Composable (ProjectDetail) -> Unit = {},
) {
    val u = Zuri.universe
    val title = (ui as? Ui.Ready)?.value?.summary?.title ?: stringResource(R.string.studio_projects)
    StudioScreen(title, (ui as? Ui.Ready)?.value?.summary?.contactName, ui, onBack, onLoad) { p ->
        val s = p.summary
        header(p)
        Row(Modifier.fillMaxWidth().padding(16.dp).glass(RoundedCornerShape(26.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val pct = if (p.tasks.isEmpty()) 0f else p.tasks.count { it.done } / p.tasks.size.toFloat()
            ProgressRing(pct, 84.dp, u.aurora) { Text("${(pct * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, color = u.ink) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                UChip(statusLabel(s.status), u.ion)
                shortDate(s.dueDate)?.let { Text(stringResource(R.string.studio_due, it), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(top = 6.dp)) }
                Text(stringResource(R.string.studio_tasks_done, p.tasks.count { it.done }, p.tasks.size), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
            }
        }
        Timer(p, busy, onStart, onStop)

        SectionHeader(stringResource(R.string.studio_tasks))
        p.tasks.sortedBy { it.done }.forEachIndexed { i, t ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).rise(i).glass(RoundedCornerShape(18.dp)).tiltClickable { onToggle(t.id, !t.done) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (t.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (t.done) u.aurora else u.inkMuted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (t.done) u.inkMuted else u.ink, textDecoration = if (t.done) TextDecoration.LineThrough else null)
                    shortDate(t.dueDate)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted) }
                }
                if (t.priority == "high" && !t.done) UChip(stringResource(R.string.studio_high), u.ember)
            }
        }
        var newTask by remember { mutableStateOf("") }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newTask, { newTask = it }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.studio_add_task)) }, singleLine = true, shape = RoundedCornerShape(16.dp))
            IconButton(onClick = { onAdd(newTask); newTask = "" }, enabled = newTask.isNotBlank() && !busy) { Icon(Icons.Rounded.Add, stringResource(R.string.studio_add_task), tint = u.ion) }
        }

        if (p.milestones.isNotEmpty()) {
            SectionHeader(stringResource(R.string.studio_milestones))
            p.milestones.forEachIndexed { i, m ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).rise(i).glass(RoundedCornerShape(18.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Flag, null, tint = if (m.completed) u.aurora else u.star)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, style = MaterialTheme.typography.bodyLarge, color = u.ink)
                        Text(listOfNotNull(shortDate(m.targetDate), m.paymentCents?.let { money(it, m.currency) }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                    }
                    if (m.needsApproval && !m.approved) UChip(stringResource(R.string.studio_needs_approval), u.star)
                }
            }
        }

        p.budget?.let { b ->
            SectionHeader(stringResource(R.string.studio_money))
            StatRow {
                StatTile(moneyShort(b.estimatedCents, b.currency), stringResource(R.string.studio_budget), u.inkSoft, 0, Modifier.weight(1f))
                StatTile(moneyShort(b.invoicedCents, b.currency), stringResource(R.string.studio_invoiced), u.star, 1, Modifier.weight(1f))
                StatTile(moneyShort(b.paidCents, b.currency), stringResource(R.string.studio_paid), u.aurora, 2, Modifier.weight(1f))
            }
            val hours = b.laborMinutes / 60.0
            Text(stringResource(R.string.studio_labor, "%.1f".format(hours)), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            if (b.estimatedCents != null && b.invoicedCents > b.estimatedCents!!) Text(stringResource(R.string.studio_over_budget), color = u.ember, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp))
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Start/stop a timer for the project, with the running time ticking live. */
@Composable
private fun Timer(p: ProjectDetail, busy: Boolean, onStart: () -> Unit, onStop: (String) -> Unit) {
    val u = Zuri.universe
    val running = p.running
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running?.id) { while (running != null) { now = System.currentTimeMillis(); delay(1000) } }
    val started = running?.startedAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() ?: runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).deepCard(RoundedCornerShape(24.dp)).padding(16.dp)) {
        if (running != null && started != null) {
            val secs = ((now - started) / 1000).coerceAtLeast(0)
            Text("%d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60), style = MaterialTheme.typography.displaySmall, color = u.aurora)
            Text(stringResource(R.string.studio_timer_running), style = MaterialTheme.typography.labelMedium, color = u.inkSoft)
            Spacer(Modifier.height(10.dp))
            LaunchButton(stringResource(R.string.studio_timer_stop), { onStop(running.id) }, Modifier.fillMaxWidth(), loading = busy, height = 48.dp,
                icon = { Icon(Icons.Rounded.Stop, null, tint = Color.White) })
        } else {
            val total = p.time.sumOf { it.minutes ?: 0 }
            Text(stringResource(R.string.studio_timer_total, total / 60, total % 60), style = MaterialTheme.typography.titleMedium, color = u.ink)
            Spacer(Modifier.height(10.dp))
            LaunchButton(stringResource(R.string.studio_timer_start), onStart, Modifier.fillMaxWidth(), loading = busy, height = 48.dp,
                icon = { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White) })
        }
    }
}

@Composable
internal fun ProgressRing(fraction: Float, size: androidx.compose.ui.unit.Dp, color: Color, content: @Composable () -> Unit) {
    val u = Zuri.universe
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 6.dp.toPx()
            val inset = w / 2
            drawArc(u.inkMuted.copy(alpha = 0.25f), -90f, 360f, false, Offset(inset, inset), Size(this.size.width - w, this.size.height - w), style = Stroke(w))
            drawArc(color, -90f, 360f * f, false, Offset(inset, inset), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
internal fun statusLabel(s: ProjectStatus) = stringResource(
    when (s) { ProjectStatus.ACTIVE -> R.string.status_active; ProjectStatus.ON_HOLD -> R.string.status_on_hold; ProjectStatus.COMPLETED -> R.string.status_completed; ProjectStatus.CANCELLED -> R.string.status_cancelled },
)
