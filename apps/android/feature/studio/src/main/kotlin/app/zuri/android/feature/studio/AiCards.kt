package app.zuri.android.feature.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.LoadingOrb
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.loop
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.business.BusinessBrief
import app.zuri.android.domain.business.Likelihood

/** A half-dial from cold to hot, with the signals that moved it. */
@Composable
internal fun LikelihoodCard(l: Likelihood) {
    val u = Zuri.universe
    val color = when { l.percent >= 70 -> u.aurora; l.percent >= 40 -> u.star; else -> u.ion }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(1).glass(RoundedCornerShape(22.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(84.dp, 50.dp), contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.size(84.dp, 84.dp).padding(6.dp)) {
                val st = 8.dp.toPx()
                drawArc(u.inkMuted.copy(alpha = 0.25f), 180f, 180f, false, style = Stroke(st, cap = StrokeCap.Round), size = Size(size.width, size.height), topLeft = Offset.Zero)
                drawArc(Brush.horizontalGradient(listOf(u.ion, u.star, u.aurora)), 180f, 180f * l.percent / 100f, false, style = Stroke(st, cap = StrokeCap.Round), size = Size(size.width, size.height), topLeft = Offset.Zero)
            }
            Text("${l.percent}%", style = MaterialTheme.typography.titleLarge, color = color)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ai_likelihood), style = MaterialTheme.typography.titleSmall, color = u.ink)
            l.evidence.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = u.inkSoft, maxLines = 2) }
            if (l.evidence.isEmpty()) Text(stringResource(R.string.ai_likelihood_none), style = MaterialTheme.typography.bodySmall, color = u.inkMuted)
        }
    }
}

/** The coach's one move for this week, why, and the message to send (copy or draft it in their chat). */
@Composable
internal fun NextMoveCard(ui: MoveUi, canChat: Boolean, onRefresh: () -> Unit, onFollowUp: (String) -> Unit) {
    val u = Zuri.universe
    val glow by loop(2600, pingPong = true, rest = 0.5f, label = "coach")
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(2).deepCard(RoundedCornerShape(26.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = u.ion.copy(alpha = 0.6f + 0.4f * glow), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ai_next_move), style = MaterialTheme.typography.labelLarge, color = u.ion, modifier = Modifier.weight(1f))
            if (ui is MoveUi.Ready || ui is MoveUi.Failed) IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.ai_refresh), tint = u.inkMuted) }
        }
        when (ui) {
            MoveUi.Idle, MoveUi.Thinking -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                LoadingOrb(null, Modifier.size(56.dp)); Text(stringResource(R.string.ai_thinking), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
            }
            is MoveUi.Failed -> Text(ui.message, color = u.ember, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            is MoveUi.Ready -> {
                Text(ui.move.move, style = MaterialTheme.typography.titleLarge, color = u.ink, modifier = Modifier.padding(top = 6.dp))
                ui.move.why?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, modifier = Modifier.padding(top = 4.dp)) }
                ui.move.message?.let { m ->
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp).glass(RoundedCornerShape(18.dp)).padding(12.dp)) {
                        Text(stringResource(R.string.ai_say), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                        Text(m, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.padding(top = 2.dp))
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pillish(Icons.Rounded.ContentCopy, stringResource(R.string.ai_copy)) { clip.setText(AnnotatedString(m)) }
                            if (canChat) Pillish(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.ai_draft_this)) { onFollowUp("Send this, adjusted to sound like me and fit the chat: $m") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Pillish(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(Modifier.deepCard(RoundedCornerShape(14.dp)).tiltClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = u.ion, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.labelLarge, color = u.ink)
    }
}

/** Pick an intent (or say your own), Zuri drafts from the real chat, you send one. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FollowUpSheet(name: String, ui: FollowUi, onDraft: (String) -> Unit, onSend: (String, app.zuri.android.domain.cloud.ReplyOption) -> Unit, onDismiss: () -> Unit) {
    val u = Zuri.universe
    var custom by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = u.cardBottom) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.ai_follow_t, name), style = MaterialTheme.typography.titleLarge, color = u.ink)
            Text(stringResource(R.string.ai_follow_s), style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            when (ui) {
                FollowUi.Idle, is FollowUi.Failed -> {
                    FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        INTENTS.forEach { (label, instruction) ->
                            Text(label, style = MaterialTheme.typography.labelLarge, color = u.ink, modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { onDraft(instruction) }.padding(horizontal = 14.dp, vertical = 11.dp))
                        }
                    }
                    OutlinedTextField(custom, { custom = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.ai_follow_custom)) }, shape = RoundedCornerShape(16.dp))
                    LaunchButton(stringResource(R.string.ai_draft), { onDraft(custom) }, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = custom.isNotBlank(), height = 48.dp)
                    if (ui is FollowUi.Failed) Text(ui.message, color = u.ember, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                FollowUi.Drafting -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 20.dp)) {
                    LoadingOrb(null, Modifier.size(56.dp)); Text(stringResource(R.string.ai_drafting), color = u.inkSoft)
                }
                is FollowUi.Options -> ui.options.forEachIndexed { i, o ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).rise(i).deepCard(RoundedCornerShape(22.dp)).padding(14.dp)) {
                        o.tone?.let { UChip(it, u.nebula) }
                        o.messages.forEach { m -> Text(m, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.padding(top = 6.dp)) }
                        o.why?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted, modifier = Modifier.padding(top = 6.dp)) }
                        LaunchButton(stringResource(R.string.ai_send), { onSend(ui.draftId, o) }, Modifier.fillMaxWidth().padding(top = 10.dp), height = 44.dp)
                    }
                }
                FollowUi.Sent -> Text(stringResource(R.string.ai_sent), color = u.aurora, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 20.dp))
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private val INTENTS = listOf(
    "Check in" to "A warm, short check-in that keeps the relationship going. No hard sell.",
    "Nudge to close" to "Gently move them to a decision on what we discussed; suggest a clear next step.",
    "Share pricing" to "Share pricing or the quote clearly and offer to answer questions.",
    "Thank them" to "Thank them sincerely for their business or their time.",
    "Win them back" to "Reconnect after a quiet spell, friendly, with a reason to talk again.",
)

/** Today's business brief: what needs doing, and how much money is at risk. */
@Composable
internal fun BriefCard(b: BusinessBrief) {
    val u = Zuri.universe
    if (b.items.isEmpty() && b.atRiskPeople == 0) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).rise(0).deepCard(RoundedCornerShape(26.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = u.star, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ai_brief), style = MaterialTheme.typography.labelLarge, color = u.star)
        }
        if (b.atRiskPeople > 0) Text(stringResource(R.string.ai_at_risk, money(b.atRiskCents), b.atRiskPeople), style = MaterialTheme.typography.titleMedium, color = u.ember, modifier = Modifier.padding(top = 8.dp))
        b.items.take(5).forEach { i ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Box(Modifier.padding(top = 6.dp).size(7.dp).glass(RoundedCornerShape(4.dp)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(i.headline, style = MaterialTheme.typography.bodyLarge, color = u.ink)
                    Text(listOfNotNull(i.contactName, i.detail).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 2)
                }
                i.amountCents?.let { Text(moneyShort(it), style = MaterialTheme.typography.titleSmall, color = u.star) }
            }
        }
    }
}

/** Ask your business anything: Zuri finds the records and gives its advice. */
@Composable
internal fun AskBusiness(ui: AskUi, onAsk: (String) -> Unit, onOpenRecord: (app.zuri.android.domain.business.FoundRecord) -> Unit, onClear: () -> Unit) {
    val u = Zuri.universe
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).glass(RoundedCornerShape(24.dp)).padding(14.dp)) {
        Text(stringResource(R.string.ai_ask_business), style = MaterialTheme.typography.labelLarge, color = u.inkMuted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.ai_ask_hint)) }, shape = RoundedCornerShape(16.dp))
            IconButton(onClick = { onAsk(q) }, enabled = q.isNotBlank() && ui !is AskUi.Working) { Icon(Icons.Rounded.AutoAwesome, stringResource(R.string.ai_ask_business), tint = u.ion) }
        }
        if (ui is AskUi.Idle) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Who owes me money?", "Which deals are stuck?", "What should I restock?").forEach { s ->
                Text(s, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1, modifier = Modifier.glass(RoundedCornerShape(12.dp)).tiltClickable { q = s; onAsk(s) }.padding(horizontal = 10.dp, vertical = 8.dp))
            }
        }
        when (ui) {
            AskUi.Idle -> Unit
            is AskUi.Working -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) { LoadingOrb(null, Modifier.size(48.dp)); Text(stringResource(R.string.ai_thinking), color = u.inkSoft) }
            is AskUi.Done -> {
                ui.found?.records?.takeIf { it.isNotEmpty() }?.let { recs ->
                    Text(stringResource(R.string.ai_found_n, recs.size), style = MaterialTheme.typography.labelMedium, color = u.inkMuted, modifier = Modifier.padding(top = 10.dp))
                    recs.take(8).forEach { r ->
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp).deepCard(RoundedCornerShape(16.dp)).tiltClickable { onOpenRecord(r) }.padding(12.dp)) {
                            Column { Text(r.title, style = MaterialTheme.typography.bodyLarge, color = u.ink); r.subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted) } }
                        }
                    }
                }
                ui.advice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = u.ink, modifier = Modifier.padding(top = 10.dp)) }
                if (ui.found?.records.isNullOrEmpty() && ui.advice == null) Text(ui.found?.note ?: stringResource(R.string.ai_no_answer), color = u.inkSoft, modifier = Modifier.padding(top = 8.dp))
                Text(stringResource(R.string.ai_clear), color = u.ion, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp).tiltClickable { q = ""; onClear() })
            }
        }
    }
}
