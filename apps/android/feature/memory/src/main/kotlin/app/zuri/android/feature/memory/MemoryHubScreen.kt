package app.zuri.android.feature.memory

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.EmptyState
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.memory.HubMemory
import app.zuri.android.domain.memory.RejectReason
import java.time.ZonedDateTime
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun kindLabel(k: String) = when (k) {
    "my_promise" -> "You promised"; "their_promise" -> "They promised"; "request_to_me" -> "Asked of you"; "event" -> "Event"
    "fact" -> "Fact"; "task" -> "Task"; "note" -> "Note"; "life_event" -> "Life event"; else -> k.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
internal fun kindColor(k: String): Color {
    val u = Zuri.universe
    return when (k) { "my_promise" -> u.star; "their_promise" -> u.aurora; "request_to_me" -> u.ion; "event" -> u.sun; "task" -> u.nebula; else -> u.inkSoft }
}

/**
 * The memory hub: everything Zuri remembers, to confirm, correct and act on. The daily deck asks
 * about new suggestions (right = right, left = wrong, up = make it a task); Teach Zuri adds
 * anything by typing or speaking; every memory opens a one-tap action sheet.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MemoryHubRoute(onBack: () -> Unit, onOpenChat: (String) -> Unit, onOpenPerson: (String, String?) -> Unit, onOpenLocal: () -> Unit, vm: MemoryHubViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val deck by vm.deck.collectAsStateWithLifecycle()
    val streak by vm.streak.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.reload() }
    val u = Zuri.universe
    var teach by remember { mutableStateOf(false) }
    var syncSheet by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<HubMemory?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    var rejecting by remember { mutableStateOf<HubMemory?>(null) }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.hub_title), onBack, subtitle = stringResource(R.string.hub_subtitle))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            when (val s = ui) {
                HubUi.Loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.hub_loading)) }
                HubUi.NotConnected -> {
                    EmptyState(Icons.Rounded.AutoAwesome, stringResource(R.string.hub_connect_t), stringResource(R.string.hub_connect_b))
                    TextButton(onClick = onOpenLocal, modifier = Modifier.padding(horizontal = 12.dp)) { Text(stringResource(R.string.hub_local)) }
                }
                is HubUi.Failed -> { EmptyState(Icons.Rounded.AutoAwesome, stringResource(R.string.hub_failed), s.message); TextButton(onClick = { vm.reload() }) { Text(stringResource(R.string.hub_retry)) } }
                is HubUi.Ready -> {
                    val st = s.value
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.glass(RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LocalFireDepartment, null, tint = if (streak > 0) u.ember else u.inkMuted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.hub_streak, streak), style = MaterialTheme.typography.labelLarge, color = u.ink)
                        }
                        Row(Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { syncSheet = true }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(stringResource(if (st.cloudSync == true) R.string.hub_sync_on else R.string.hub_sync_off), style = MaterialTheme.typography.labelLarge, color = if (st.cloudSync == true) u.aurora else u.inkSoft)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(stringResource(R.string.hub_local_short), style = MaterialTheme.typography.labelLarge, color = u.ion, modifier = Modifier.tiltClickable(onClick = onOpenLocal).padding(6.dp))
                    }
                    if (st.accuracy.isNotEmpty()) AccuracyMeter(st.accuracy)
                    if (deck.isNotEmpty()) {
                        Text(stringResource(R.string.hub_deck, deck.size), style = MaterialTheme.typography.titleMedium, color = u.ink, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
                        Text(stringResource(R.string.hub_deck_hint), style = MaterialTheme.typography.labelMedium, color = u.inkMuted, modifier = Modifier.padding(horizontal = 20.dp))
                        Deck(deck, onRight = vm::confirm, onLeft = { rejecting = it }, onUp = vm::swipeTask)
                    }
                    LaunchButton(stringResource(R.string.hub_teach), { teach = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), height = 52.dp,
                        icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp)) })
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(null to "All", "item" to "Promises & tasks", "insight" to "About people", "life_event" to "Life events", "business_fact" to "Business", "advisor_memory" to "About you")
                            .forEach { (k, l) -> FilterChip(filter == k, { filter = k }, { Text(l) }) }
                    }
                    val shown = st.feed.filter { filter == null || it.source == filter }
                    if (shown.isEmpty()) Text(stringResource(R.string.hub_empty), color = u.inkSoft, modifier = Modifier.padding(20.dp))
                    shown.forEachIndexed { i, m -> MemoryRow(m, i) { picked = m } }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
    picked?.let { m -> ActionSheet(m, vm, onOpenChat, onOpenPerson) { picked = null } }
    rejecting?.let { m -> ReasonSheet({ rejecting = null }) { r -> vm.reject(m, r); rejecting = null } }
    if (teach) TeachSheet(vm) { teach = false; vm.clearTeach() }
    if (syncSheet) SyncSheet((ui as? HubUi.Ready)?.value?.cloudSync == true, { syncSheet = false }) { on, purge -> vm.setCloudSync(on, purge); syncSheet = false }
}

@Composable
private fun stringResource(id: Int, vararg args: Any) = androidx.compose.ui.res.stringResource(id, *args)

@Composable
internal fun MemoryRow(m: HubMemory, i: Int, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).rise(i).glass(RoundedCornerShape(20.dp)).tiltClickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.Top) {
        m.contactName?.let { Orb(34.dp, skinFor(m.contactId ?: it), label = initialOf(it)); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                UChip(kindLabel(m.kind), kindColor(m.kind))
                if (m.pinned) Icon(Icons.Rounded.PushPin, null, tint = u.star, modifier = Modifier.size(14.dp))
                if (m.suggested) UChip("Check", u.inkMuted)
            }
            Text(m.text, style = MaterialTheme.typography.bodyLarge, color = if (m.open) u.ink else u.inkMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(listOfNotNull(m.contactName, m.dueAt?.let { "due " + it.take(10) }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
        }
    }
}

/** 30-day accuracy per kind: how often Zuri's suggestions were right. */
@Composable
private fun AccuracyMeter(acc: List<app.zuri.android.domain.memory.KindAccuracy>) {
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Text(stringResource(R.string.hub_accuracy), style = MaterialTheme.typography.labelLarge, color = u.inkMuted)
        acc.filter { it.confirmed + it.rejected + it.edited > 0 }.forEach { a ->
            val rate = (a.rate ?: (a.confirmed.toDouble() / (a.confirmed + a.rejected + a.edited).coerceAtLeast(1))).coerceIn(0.0, 1.0)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(kindLabel(a.kind), style = MaterialTheme.typography.labelMedium, color = u.ink, modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(8.dp).glass(RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth(rate.toFloat()).height(8.dp).deepCard(RoundedCornerShape(4.dp)))
                }
                Text("${(rate * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = if (rate >= 0.8) u.aurora else if (rate >= 0.5) u.star else u.ember, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** A stack of cards: drag right to confirm, left to reject (with a reason), up to make a task. */
@Composable
private fun Deck(cards: List<HubMemory>, onRight: (HubMemory) -> Unit, onLeft: (HubMemory) -> Unit, onUp: (HubMemory) -> Unit) {
    val u = Zuri.universe
    val top = cards.firstOrNull() ?: return
    val x = remember(top.id) { Animatable(0f) }
    val y = remember(top.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth().height(250.dp).padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        cards.take(3).asReversed().forEachIndexed { rev, m ->
            val depth = cards.take(3).size - 1 - rev
            val isTop = depth == 0
            Column(
                Modifier.fillMaxWidth().height(210.dp)
                    .graphicsLayer {
                        if (isTop) { translationX = x.value; translationY = y.value; rotationZ = x.value / 30f }
                        else { translationY = depth * 10.dp.toPx(); val s = 1f - depth * 0.05f; scaleX = s; scaleY = s; alpha = 1f - depth * 0.25f }
                    }
                    .then(if (isTop) Modifier.pointerInput(m.id) {
                        detectDragGestures(onDragEnd = {
                            val w = 110.dp.toPx()
                            when {
                                x.value > w -> scope.launch { x.animateTo(1200f); onRight(m) }
                                x.value < -w -> scope.launch { x.animateTo(0f); y.animateTo(0f); onLeft(m) }
                                y.value < -w -> scope.launch { y.animateTo(-1400f); onUp(m) }
                                else -> { scope.launch { x.animateTo(0f) }; scope.launch { y.animateTo(0f) } }
                            }
                        }) { _, d -> scope.launch { x.snapTo(x.value + d.x) }; scope.launch { y.snapTo((y.value + d.y).coerceAtMost(40f)) } }
                    } else Modifier)
                    .deepCard(RoundedCornerShape(26.dp)).padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UChip(kindLabel(m.kind), kindColor(m.kind)); Spacer(Modifier.weight(1f))
                    m.contactName?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = u.inkSoft) }
                }
                Text(m.text, style = MaterialTheme.typography.titleLarge, color = u.ink, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).weight(1f))
                if (isTop) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("← Wrong", color = u.ember.copy(alpha = 0.4f + 0.6f * (-x.value / 300f).coerceIn(0f, 1f)), style = MaterialTheme.typography.labelLarge)
                    Text("↑ Task", color = u.nebula.copy(alpha = 0.4f + 0.6f * (-y.value / 300f).coerceIn(0f, 1f)), style = MaterialTheme.typography.labelLarge)
                    Text("Right →", color = u.aurora.copy(alpha = 0.4f + 0.6f * (x.value / 300f).coerceIn(0f, 1f)), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ReasonSheet(onDismiss: () -> Unit, onReason: (RejectReason) -> Unit) {
    val u = Zuri.universe
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.hub_why_wrong), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.hub_why_wrong_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RejectReason.entries.forEach { r -> Text(r.label, color = u.ink, style = MaterialTheme.typography.labelLarge, modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { onReason(r) }.padding(horizontal = 14.dp, vertical = 11.dp)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Teach Zuri anything, typed or spoken: facts, reminders, promises. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TeachSheet(vm: MemoryHubViewModel, onDismiss: () -> Unit) {
    val u = Zuri.universe
    val result by vm.teaching.collectAsStateWithLifecycle()
    val busy by vm.teachBusy.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { text = if (text.isBlank()) it else "$text $it" }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.hub_teach), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.hub_teach_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f).height(110.dp), placeholder = { Text(stringResource(R.string.hub_teach_hint)) }, shape = RoundedCornerShape(16.dp))
                IconButton(onClick = {
                    runCatching { speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
                }) { Icon(Icons.Rounded.Mic, stringResource(R.string.hub_speak), tint = u.ion) }
            }
            LaunchButton(stringResource(R.string.hub_teach_go), { vm.teach(text); text = "" }, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = text.isNotBlank(), loading = busy, height = 48.dp)
            result?.let { r ->
                r.onSuccess { t ->
                    Text(stringResource(R.string.hub_learned, t.items.size), style = MaterialTheme.typography.titleSmall, color = u.aurora, modifier = Modifier.padding(top = 14.dp))
                    t.items.forEach { m -> Text("• ${kindLabel(m.kind)}: ${m.text}", style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.padding(top = 4.dp)) }
                    t.needsPerson.forEach { n ->
                        Text(stringResource(R.string.hub_who, n.personName), style = MaterialTheme.typography.titleSmall, color = u.ink, modifier = Modifier.padding(top = 12.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            n.candidates.forEach { (id, name) -> Text(name, color = u.ink, modifier = Modifier.glass(RoundedCornerShape(14.dp)).tiltClickable { vm.setPerson(n.itemId, id) }.padding(horizontal = 12.dp, vertical = 9.dp)) }
                        }
                    }
                }.onFailure { Text(it.message ?: "", color = u.ember, modifier = Modifier.padding(top = 12.dp)) }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** The privacy switch: the phone's own memories go to the account only while this is on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SyncSheet(on: Boolean, onDismiss: () -> Unit, onSet: (Boolean, Boolean) -> Unit) {
    val u = Zuri.universe
    var askPurge by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.hub_sync_t), style = MaterialTheme.typography.titleMedium, color = u.ink)
                    Text(stringResource(R.string.hub_sync_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
                }
                Switch(on, { v -> if (v) onSet(true, false) else askPurge = true })
            }
            Spacer(Modifier.height(28.dp))
        }
    }
    if (askPurge) AlertDialog(
        onDismissRequest = { askPurge = false },
        title = { Text(stringResource(R.string.hub_purge_t)) },
        text = { Text(stringResource(R.string.hub_purge_b)) },
        confirmButton = { TextButton(onClick = { askPurge = false; onSet(false, true) }) { Text(stringResource(R.string.hub_purge_yes), color = u.ember) } },
        dismissButton = { TextButton(onClick = { askPurge = false; onSet(false, false) }) { Text(stringResource(R.string.hub_purge_keep)) } },
    )
}

private data class SheetAction(val icon: ImageVector, val label: String, val color: Color?, val run: () -> Unit)

/** Every memory's one-tap actions: calendar (both calendars), task with reminder, follow up, pin, chat, ask, done, forget. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ActionSheet(m: HubMemory, vm: MemoryActionsVm, onOpenChat: (String) -> Unit, onOpenPerson: (String, String?) -> Unit, onDismiss: () -> Unit) {
    val u = Zuri.universe
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val note by vm.note.collectAsStateWithLifecycle()
    val answer by vm.answer.collectAsStateWithLifecycle()
    val followup by vm.followup.collectAsStateWithLifecycle()
    var when_ by remember { mutableStateOf<String?>(null) } // "task" or "calendar": choosing a time
    var pendingCal by remember { mutableStateOf<ZonedDateTime?>(null) }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        pendingCal?.let { at -> vm.calendar(m, at) { item -> phoneEvent(ctx, item.text, at) } }; pendingCal = null
    }
    LaunchedEffect(Unit) { vm.note.value = null; vm.answer.value = null }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            UChip(kindLabel(m.kind), kindColor(m.kind))
            Text(m.text, style = MaterialTheme.typography.titleLarge, color = u.ink, modifier = Modifier.padding(top = 8.dp))
            m.contactName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft) }
            note?.let { n -> Text(when (n) { is ActionNote.Ok -> n.text; is ActionNote.Err -> n.text }, color = if (n is ActionNote.Ok) u.aurora else u.ember, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
            when (val w = when_) {
                null -> FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    buildList {
                        add(SheetAction(Icons.Rounded.CalendarMonth, "Add to calendar", null) { when_ = "calendar" })
                        add(SheetAction(Icons.Rounded.TaskAlt, "Make it a task", null) { when_ = "task" })
                        if (m.contactId != null) add(SheetAction(Icons.AutoMirrored.Rounded.Send, "Follow up", u.ion) { vm.followUp(m) })
                        if (m.contactId != null && !m.pinned) add(SheetAction(Icons.Rounded.PushPin, "Pin to ${m.contactName ?: "person"}", null) { vm.pin(m) })
                        if (m.conversationId != null) add(SheetAction(Icons.Rounded.Chat, "Open chat", null) { scope.launch { vm.chatFor(m)?.let { onOpenChat(it); onDismiss() } ?: run { vm.note.value = ActionNote.Err("That chat isn't on this phone") } } })
                        add(SheetAction(Icons.Rounded.AutoAwesome, "Ask Zuri about this", null) { vm.ask(m) })
                        m.contactId?.let { cid -> add(SheetAction(Icons.Rounded.Person, "Everything about ${m.contactName ?: "them"}", null) { onOpenPerson(cid, m.contactName); onDismiss() }) }
                        if (m.open && m.source == "item") add(SheetAction(Icons.Rounded.CheckCircle, "Done", u.aurora) { vm.done(m); onDismiss() })
                        add(SheetAction(Icons.Rounded.Delete, "Forget", u.ember) { vm.forget(m); onDismiss() })
                    }.forEach { a ->
                        Row(Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable(onClick = a.run).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(a.icon, null, tint = a.color ?: u.ion, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(a.label, style = MaterialTheme.typography.labelLarge, color = a.color ?: u.ink)
                        }
                    }
                }
                else -> {
                    Text(if (w == "task") "Remind me" else "When", style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 12.dp))
                    val now = ZonedDateTime.now().withSecond(0).withNano(0)
                    val due = m.dueAt?.let { runCatching { java.time.OffsetDateTime.parse(it).atZoneSameInstant(java.time.ZoneId.systemDefault()) }.getOrNull() }
                    FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(
                            due?.takeIf { it.isAfter(now) }?.let { "When it's due" to it },
                            "In 1 hour" to now.plusHours(1),
                            "Tonight 19:00" to now.withHour(19).withMinute(0).let { if (it.isBefore(now)) it.plusDays(1) else it },
                            "Tomorrow 09:00" to now.plusDays(1).withHour(9).withMinute(0),
                            "Next week" to now.plusWeeks(1).withHour(9).withMinute(0),
                        ).forEach { (label, at) ->
                            Text(label, color = u.ink, style = MaterialTheme.typography.labelLarge, modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable {
                                if (w == "task") vm.task(m, at) else {
                                    val needed = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
                                    if (needed.isEmpty()) vm.calendar(m, at) { item -> phoneEvent(ctx, item.text, at) } else { pendingCal = at; calPerm.launch(needed.toTypedArray()) }
                                }
                                when_ = null
                            }.padding(horizontal = 14.dp, vertical = 11.dp))
                        }
                    }
                    TextButton(onClick = { when_ = null }) { Text("Back") }
                }
            }
            answer?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.padding(top = 6.dp).glass(RoundedCornerShape(16.dp)).padding(12.dp)) }
            followup?.takeIf { it.first.id == m.id }?.let { (_, msgs) ->
                Column(Modifier.fillMaxWidth().padding(top = 8.dp).deepCard(RoundedCornerShape(20.dp)).padding(14.dp)) {
                    Text("Zuri's follow-up", style = MaterialTheme.typography.labelLarge, color = u.ion)
                    msgs.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.padding(top = 6.dp)) }
                    LaunchButton("Send from my WhatsApp", { vm.sendFollowUp(m, msgs) }, Modifier.fillMaxWidth().padding(top = 10.dp), height = 44.dp)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/**
 * Writes the event to the phone's own calendar (Google Calendar's primary, else the first writable
 * one) and returns its id, so later moves can be synced both ways. Null without permission.
 */
internal fun phoneEvent(ctx: Context, title: String, at: ZonedDateTime): String? = runCatching {
    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    val cr = ctx.contentResolver
    val calId = cr.query(
        CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY),
        "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1", null, null,
    )?.use { c -> var best: Long? = null; while (c.moveToNext()) { val id = c.getLong(0); if (c.getInt(1) == 1) { best = id; break }; if (best == null) best = id }; best } ?: return null
    val start = at.toInstant().toEpochMilli()
    val v = ContentValues().apply {
        put(CalendarContract.Events.CALENDAR_ID, calId); put(CalendarContract.Events.TITLE, title.take(120))
        put(CalendarContract.Events.DTSTART, start); put(CalendarContract.Events.DTEND, start + 60 * 60 * 1000)
        put(CalendarContract.Events.EVENT_TIMEZONE, at.zone.id); put(CalendarContract.Events.DESCRIPTION, "From Zuri")
    }
    cr.insert(CalendarContract.Events.CONTENT_URI, v)?.lastPathSegment
}.getOrNull()
