package app.zuri.android.feature.documents

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Paid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document

private data class Act(val icon: ImageVector, val label: String, val color: Color?, val onClick: () -> Unit)

/** One document (M11): the paper, where it is in its life, the next best step, and everything you can do with it. */
@Composable
fun DocumentRoute(
    onBack: () -> Unit, onOpenDoc: (String) -> Unit, onEdit: (String) -> Unit, onPdf: (String) -> Unit,
    onOpenContact: (String) -> Unit = {}, vm: DocumentViewModel = hiltViewModel(),
) {
    val people by vm.people.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val quality by vm.quality.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(opened) { opened?.let { vm.opened.value = null; onOpenDoc(it) } }
    LaunchedEffect(gone) { if (gone) onBack() }
    val u = Zuri.universe
    val ctx = LocalContext.current
    var sending by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // Straight after "Save & send": open the send step once the document has loaded.
    var autoSend by remember { mutableStateOf(vm.sendOnOpen) }
    LaunchedEffect(ui) { if (autoSend && ui is DocsUi.Ready) { autoSend = false; sending = true; vm.loadPeople() } }
    val title = (ui as? DocsUi.Ready)?.value?.doc?.let { listOfNotNull(it.type.label, it.number).joinToString(" ") } ?: stringResource(R.string.docs_title)
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title, onBack, subtitle = (ui as? DocsUi.Ready)?.value?.doc?.clientName)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            DocsState(ui, { vm.load() }) { v ->
                val d = v.doc
                PaperPreview(d, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp))
                // Who it's linked to (and sent to), when the addressee is someone else: tap to open them.
                d.contactId?.let { cid ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).glass(RoundedCornerShape(16.dp)).tiltClickable { onOpenContact(cid) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (d.billTo != null && d.billTo!!.name != d.recipientName) stringResource(R.string.docs_bill_vs_send, d.billTo!!.name, d.recipientName ?: "") else stringResource(R.string.docs_client_is, d.recipientName ?: ""),
                            style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.weight(1f),
                        )
                        Text(stringResource(R.string.docs_open_client), style = MaterialTheme.typography.labelLarge, color = u.ion)
                    }
                }
                Lifecycle(d)
                NextStep(d, busy, onSend = { sending = true; vm.loadPeople() }, onPaid = { vm.setStatus(DocStatus.PAID) }, onConvert = { vm.convert() }, onAccept = { vm.setStatus(DocStatus.ACCEPTED) })
                note?.let { n ->
                    Text(
                        if (n == "SENT") stringResource(R.string.docs_sent_ok) else n, color = if (n == "SENT") u.aurora else u.ember,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                Actions(buildList {
                    add(Act(Icons.Rounded.PictureAsPdf, stringResource(R.string.docs_view_pdf), null) { onPdf(d.id) })
                    add(Act(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.docs_send_wa), u.aurora) { sending = true; vm.loadPeople() })
                    d.shareToken?.let { t -> add(Act(Icons.Rounded.Link, stringResource(R.string.docs_share_link), null) {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${d.type.label} ${d.number.orEmpty()}: ${vm.shareLink(t)}"), null))
                    }) }
                    if (d.editable) add(Act(Icons.Rounded.Edit, stringResource(R.string.docs_edit), null) { onEdit(d.id) })
                    d.type.convertsTo?.let { to -> add(Act(Icons.Rounded.SwapHoriz, stringResource(R.string.docs_convert_to, to.label), u.ion) { vm.convert() }) }
                    if (d.type == DocType.INVOICE && d.status != DocStatus.PAID) add(Act(Icons.Rounded.Paid, stringResource(R.string.docs_mark_paid), u.aurora) { vm.setStatus(DocStatus.PAID) })
                    if (d.type.group == app.zuri.android.domain.documents.DocGroup.QUOTES || d.type.group == app.zuri.android.domain.documents.DocGroup.AGREEMENTS) {
                        if (d.status != DocStatus.ACCEPTED) add(Act(Icons.Rounded.ThumbUp, stringResource(R.string.docs_mark_accepted), u.aurora) { vm.setStatus(DocStatus.ACCEPTED) })
                        if (d.status != DocStatus.REJECTED) add(Act(Icons.Rounded.ThumbDown, stringResource(R.string.docs_mark_rejected), null) { vm.setStatus(DocStatus.REJECTED) })
                    }
                    if (d.status == DocStatus.DRAFT || d.status == DocStatus.GENERATED) add(Act(Icons.Rounded.CheckCircle, stringResource(R.string.docs_mark_sent), null) { vm.setStatus(DocStatus.SENT) })
                    if (!d.editable) add(Act(Icons.Rounded.EditNote, stringResource(R.string.docs_revise), null) { vm.revise() })
                    add(Act(Icons.Rounded.ContentCopy, stringResource(R.string.docs_duplicate), null) { vm.duplicate() })
                    add(Act(Icons.Rounded.Verified, stringResource(R.string.docs_check), null) { vm.check() })
                    add(Act(Icons.Rounded.Delete, stringResource(if (d.editable) R.string.docs_delete else R.string.docs_archive), u.ember) { deleting = true })
                })
                if (busy != null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
                quality?.let { q -> QualityCard(q) }
                AskZuri(d, v.chat, busy == "chat") { vm.ask(it) }
                if (d.aiSummary != null) {
                    SectionTitle(stringResource(R.string.docs_summary))
                    Text(d.aiSummary!!, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(horizontal = 20.dp))
                }
                if (v.versions.size > 1) {
                    SectionTitle(stringResource(R.string.docs_versions))
                    v.versions.forEachIndexed { i, ver -> DocRow(ver, i) { if (ver.id != d.id) onOpenDoc(ver.id) } }
                }
                if (v.events.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.docs_history))
                    v.events.take(12).forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                            Box(Modifier.padding(top = 6.dp).size(8.dp).deepCard(CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Text(e.type.replace('_', ' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.weight(1f))
                            Text(shortDay(e.at) ?: "", style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                        }
                    }
                }
                Spacer(Modifier.height(96.dp))
                if (sending) {
                    val waResults by vm.waResults.collectAsStateWithLifecycle()
                    SendSheet(d, waResults, { vm.searchWa(it) }, { sending = false }) { caption, to -> sending = false; vm.send(caption, to) }
                }
                if (deleting) AlertDialog(
                    onDismissRequest = { deleting = false },
                    title = { Text(stringResource(if (d.editable) R.string.docs_delete_t else R.string.docs_archive_t)) },
                    text = { Text(stringResource(if (d.editable) R.string.docs_delete_b else R.string.docs_archive_b)) },
                    confirmButton = { TextButton(onClick = { deleting = false; vm.delete() }) { Text(stringResource(if (d.editable) R.string.docs_delete else R.string.docs_archive), color = u.ember) } },
                    dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.docs_cancel)) } },
                )
            }
        }
        (ui as? DocsUi.Ready)?.value?.doc?.let { d ->
            Row(Modifier.fillMaxWidth().padding(12.dp).deepCard(RoundedCornerShape(24.dp)).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                app.zuri.android.core.ui.universe.GhostButton(stringResource(R.string.docs_view_pdf), { onPdf(d.id) }, Modifier.weight(1f))
                LaunchButton(stringResource(R.string.docs_send_wa), { sending = true; vm.loadPeople() }, Modifier.weight(1.4f), loading = busy == "send", height = 50.dp,
                    icon = { Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color.White, modifier = Modifier.size(18.dp)) })
            }
        }
    }
}

/** Draft → Ready → Sent → Viewed → Accepted/Paid, lit up to where this document is. */
@Composable
private fun Lifecycle(d: Document) {
    val u = Zuri.universe
    val end = when (d.type) { DocType.INVOICE -> DocStatus.PAID; DocType.RECEIPT -> DocStatus.PAID; else -> DocStatus.ACCEPTED }
    val steps = listOf(DocStatus.DRAFT, DocStatus.GENERATED, DocStatus.SENT, DocStatus.VIEWED, end)
    val reached = when (d.status) {
        DocStatus.DRAFT -> 0; DocStatus.GENERATED, DocStatus.DOWNLOADED -> 1; DocStatus.SENT -> 2; DocStatus.VIEWED -> 3
        DocStatus.ACCEPTED, DocStatus.PAID -> 4; DocStatus.REJECTED, DocStatus.EXPIRED, DocStatus.ARCHIVED -> -1
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(20.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (reached < 0) { Pill(d.status.label, statusColor(d.status)); return@Row }
        steps.forEachIndexed { i, s ->
            val on = i <= reached
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(Modifier.size(if (i == reached) 14.dp else 10.dp).then(if (on) Modifier.deepCard(CircleShape) else Modifier.glass(CircleShape)), contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(6.dp).glass(CircleShape))
                }
                Text(s.label, style = MaterialTheme.typography.labelSmall, color = if (i == reached) statusColor(s) else if (on) u.inkSoft else u.inkMuted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The one thing that moves the money forward from here. */
@Composable
private fun NextStep(d: Document, busy: String?, onSend: () -> Unit, onPaid: () -> Unit, onConvert: () -> Unit, onAccept: () -> Unit) {
    val (label, why, action) = when {
        d.status == DocStatus.DRAFT || d.status == DocStatus.GENERATED -> Triple(R.string.docs_next_send, R.string.docs_next_send_why, onSend.takeIf { d.contactId != null })
        d.type == DocType.QUOTATION && d.status == DocStatus.ACCEPTED -> Triple(R.string.docs_next_invoice, R.string.docs_next_invoice_why, onConvert)
        d.type == DocType.QUOTATION && (d.status == DocStatus.SENT || d.status == DocStatus.VIEWED) -> Triple(R.string.docs_next_accept, R.string.docs_next_accept_why, onAccept)
        d.outstanding -> Triple(R.string.docs_next_paid, R.string.docs_next_paid_why, onPaid)
        else -> return
    }
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(0).deepCard(RoundedCornerShape(24.dp)).padding(16.dp)) {
        Text(stringResource(R.string.docs_next), style = MaterialTheme.typography.labelMedium, color = u.inkMuted)
        Text(stringResource(why), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(vertical = 6.dp))
        if (action != null) LaunchButton(stringResource(label), action, Modifier.fillMaxWidth(), loading = busy != null, height = 48.dp)
    }
}

@Composable
private fun Actions(acts: List<Act>) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        acts.forEach { a ->
            Row(Modifier.glass(RoundedCornerShape(18.dp)).tiltClickable(onClick = a.onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(a.icon, null, tint = a.color ?: u.ion, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(a.label, style = MaterialTheme.typography.labelLarge, color = a.color ?: u.ink)
            }
        }
    }
}

/** Change the document by saying it ("add 16% VAT", "due in 14 days"); Zuri edits and explains. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AskZuri(d: Document, chat: List<Pair<String, String>>, working: Boolean, onAsk: (String) -> Unit) {
    val u = Zuri.universe
    var text by remember { mutableStateOf("") }
    SectionTitle(stringResource(R.string.docs_ask_zuri))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).glass(RoundedCornerShape(22.dp)).padding(12.dp)) {
        chat.takeLast(4).forEach { (role, msg) ->
            Text(msg, style = MaterialTheme.typography.bodyMedium, color = if (role == "user") u.ion else u.ink,
                modifier = Modifier.padding(vertical = 3.dp).then(if (role == "user") Modifier.padding(start = 24.dp) else Modifier.padding(end = 24.dp)))
        }
        if (!d.editable) Text(stringResource(R.string.docs_ask_locked), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (if (d.type.priced) listOf("Add 16% VAT to every line", "Give a 10% discount", "Due in 14 days", "Make the notes more formal") else listOf("Make it more formal", "Add a confidentiality clause", "Shorten the scope section"))
                .forEach { s -> Text(s, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, modifier = Modifier.glass(RoundedCornerShape(12.dp)).tiltClickable { text = s }.padding(horizontal = 10.dp, vertical = 8.dp)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.docs_ask_hint)) }, shape = RoundedCornerShape(16.dp), enabled = !working)
            IconButton(onClick = { onAsk(text); text = "" }, enabled = text.isNotBlank() && !working) { Icon(Icons.Rounded.AutoAwesome, stringResource(R.string.docs_ask_zuri), tint = u.ion) }
        }
    }
}

@Composable
private fun QualityCard(q: app.zuri.android.domain.documents.QualityReport) {
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.docs_quality), style = MaterialTheme.typography.titleSmall, color = u.ink, modifier = Modifier.weight(1f))
            Pill("${q.score}/100", if (q.score >= 80) u.aurora else if (q.score >= 60) u.star else u.ember)
        }
        q.issues.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.padding(top = 3.dp)) }
        q.recommendation?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = u.ink, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** Send on WhatsApp: who it goes to (change it to any WhatsApp contact), the message, and Send. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SendSheet(
    d: Document, results: List<app.zuri.android.domain.cloud.WhatsAppContact>, onSearch: (String) -> Unit,
    onDismiss: () -> Unit, onSend: (String?, String?) -> Unit,
) {
    val u = Zuri.universe
    var caption by remember { mutableStateOf("${d.title.ifBlank { d.type.label }} — ${d.number.orEmpty()}") }
    var to by remember { mutableStateOf<app.zuri.android.domain.cloud.WhatsAppContact?>(null) }
    var picking by remember { mutableStateOf(d.contactId == null) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.docs_send_wa), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.docs_send_b), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            Text(stringResource(R.string.docs_sending_to), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 12.dp))
            val current = to ?: d.contactId?.let { app.zuri.android.domain.cloud.WhatsAppContact(it, d.recipientName ?: "—", null, null) }
            if (current != null && !picking) WhatsAppRow(current, trailing = { Text(stringResource(R.string.docs_change), color = u.ion, style = MaterialTheme.typography.labelLarge) }) { picking = true }
            if (picking) WhatsAppPicker(results, onSearch, { c -> to = c; picking = false }, max = 6)
            OutlinedTextField(caption, { caption = it }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text(stringResource(R.string.docs_caption)) }, shape = RoundedCornerShape(16.dp))
            LaunchButton(stringResource(R.string.docs_send_to_name, current?.name ?: ""), { onSend(caption, to?.id) }, Modifier.fillMaxWidth().padding(top = 14.dp),
                enabled = current != null && !picking, height = 52.dp, icon = { Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color.White, modifier = Modifier.size(18.dp)) })
            Spacer(Modifier.height(28.dp))
        }
    }
}
