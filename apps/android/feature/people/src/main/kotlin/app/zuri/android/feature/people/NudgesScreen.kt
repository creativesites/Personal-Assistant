package app.zuri.android.feature.people

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.EmptyState
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.town.Face
import app.zuri.android.core.ui.town.GhostButton
import app.zuri.android.core.ui.town.LaunchButton
import app.zuri.android.core.ui.town.LoadingOrb
import app.zuri.android.core.ui.town.TownChip
import app.zuri.android.core.ui.town.deepCard
import app.zuri.android.core.ui.town.glass
import app.zuri.android.core.ui.town.rise
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.Problem
import app.zuri.android.domain.cloud.Nudge
import app.zuri.android.domain.cloud.Relations
import app.zuri.android.domain.cloud.Standing
import app.zuri.android.domain.cloud.Trend
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class NudgesViewModel @Inject constructor(private val relations: Relations) : ViewModel() {
    data class State(
        val nudges: Loaded<List<Nudge>>? = null,
        val standings: Loaded<List<Standing>>? = null,
        /** The nudge being sent, rewritten or dismissed. */
        val busy: String? = null,
        val problem: String? = null,
    )

    val state = MutableStateFlow(State())

    init { load() }

    fun load() = viewModelScope.launch { refresh() }

    private suspend fun refresh() = coroutineScope {
        val n = async { relations.nudges() }
        val s = async { relations.standings() }
        val nudges = n.await()
        val standings = s.await()
        state.update { it.copy(nudges = nudges, standings = standings) }
    }

    fun send(id: String) = act(id) { relations.send(id) }
    fun dismiss(id: String) = act(id) { relations.dismiss(id) }
    fun rewrite(id: String, instruction: String?) = act(id) { relations.rewrite(id, instruction) }

    private fun act(id: String, step: suspend () -> Problem) {
        if (state.value.busy != null) return
        state.update { it.copy(busy = id, problem = null) }
        viewModelScope.launch {
            val problem = step()
            // Re-read either way: after a failed send the server is the judge of what went out.
            refresh()
            state.update { it.copy(busy = null, problem = problem) }
        }
    }
}

/** Neighbours → Nudges: who to say hello to, and who is drifting. */
@Composable
fun NudgesRoute(onBack: () -> Unit, onOpenContact: (String) -> Unit, viewModel: NudgesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    NudgesContent(state, onBack, viewModel::send, viewModel::dismiss, viewModel::rewrite, onOpenContact, { viewModel.load() })
}

@Composable
fun NudgesContent(
    state: NudgesViewModel.State, onBack: () -> Unit = {}, onSend: (String) -> Unit = {}, onDismiss: (String) -> Unit = {},
    onRewrite: (String, String?) -> Unit = { _, _ -> }, onOpenContact: (String) -> Unit = {}, onRetry: () -> Unit = {},
) {
    val u = Zuri.town
    var sending by rememberSaveable { mutableStateOf<String?>(null) }
    var rewriting by rememberSaveable { mutableStateOf<String?>(null) }
    val nudges = (state.nudges as? Loaded.Ok)?.value.orEmpty()
    val slipping = (state.standings as? Loaded.Ok)?.value.orEmpty().filter { it.slipping }.sortedBy { it.score }.take(12)
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.nudges_title), onBack, subtitle = stringResource(R.string.nudges_eyebrow))
        when {
            state.nudges == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.nudges_loading)) }
            state.nudges is Loaded.NotConnected -> EmptyState(Icons.Rounded.CloudOff, stringResource(R.string.nudges_signin_t), stringResource(R.string.nudges_signin_b))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                state.problem?.let { p -> item(key = "problem") { Note(p) } }
                (state.nudges as? Loaded.Failed)?.let { f ->
                    item(key = "failed") {
                        Note(f.message)
                        Box(Modifier.padding(horizontal = 16.dp)) { GhostButton(stringResource(R.string.nudges_retry), onRetry, Modifier.fillMaxWidth()) }
                    }
                }
                if (nudges.isEmpty() && state.nudges is Loaded.Ok) item(key = "none") {
                    EmptyState(Icons.Rounded.WavingHand, stringResource(R.string.nudges_none_t), stringResource(R.string.nudges_none_b))
                }
                items(nudges, key = { it.id }) { n ->
                    NudgeCard(n, busy = state.busy == n.id, enabled = state.busy == null, onSend = { sending = n.id }, onRewrite = { rewriting = n.id }, onDismiss = { onDismiss(n.id) },
                        onOpen = { n.contactId?.let(onOpenContact) })
                }
                if (slipping.isNotEmpty()) {
                    item(key = "slipping_h") { SectionHeader(stringResource(R.string.nudges_slipping)) }
                    items(slipping, key = { "s_" + it.contactId }) { s -> StandingRow(s) { onOpenContact(s.contactId) } }
                }
                (state.standings as? Loaded.Failed)?.let { f -> item(key = "standings_failed") { Note(stringResource(R.string.nudges_standings_failed, f.message)) } }
            }
        }
    }
    nudges.firstOrNull { it.id == sending }?.let { n ->
        AlertDialog(
            onDismissRequest = { sending = null },
            title = { Text(stringResource(R.string.nudges_send_t, n.name)) },
            text = { Text(n.draft.orEmpty()) },
            confirmButton = { TextButton(onClick = { sending = null; onSend(n.id) }) { Text(stringResource(R.string.nudges_send)) } },
            dismissButton = { TextButton(onClick = { sending = null }) { Text(stringResource(R.string.nudges_cancel)) } },
        )
    }
    nudges.firstOrNull { it.id == rewriting }?.let { n ->
        var how by rememberSaveable(n.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rewriting = null },
            title = { Text(stringResource(R.string.nudges_rewrite_t)) },
            text = { OutlinedTextField(how, { how = it.take(500) }, placeholder = { Text(stringResource(R.string.nudges_rewrite_hint), color = u.inkMuted) }, shape = RoundedCornerShape(16.dp)) },
            confirmButton = { TextButton(onClick = { rewriting = null; onRewrite(n.id, how) }) { Text(stringResource(R.string.nudges_rewrite)) } },
            dismissButton = { TextButton(onClick = { rewriting = null }) { Text(stringResource(R.string.nudges_cancel)) } },
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Zuri.town.coral, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}

@Composable
private fun NudgeCard(n: Nudge, busy: Boolean, enabled: Boolean, onSend: () -> Unit, onRewrite: () -> Unit, onDismiss: () -> Unit, onOpen: () -> Unit) {
    val u = Zuri.town
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp).rise().deepCard(RoundedCornerShape(26.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Face(44.dp, skinFor(n.contactId ?: n.id)) { Text(n.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.name, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.title, style = MaterialTheme.typography.bodySmall, color = u.inkSoft)
            }
        }
        n.body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = u.inkMuted, modifier = Modifier.padding(top = 8.dp)) }
        n.draft?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).glass(RoundedCornerShape(18.dp)).padding(14.dp))
        }
        Spacer(Modifier.height(12.dp))
        if (n.draft != null) LaunchButton(stringResource(R.string.nudges_send), onSend, loading = busy, enabled = enabled)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onRewrite, enabled = enabled) { Text(stringResource(if (n.draft == null) R.string.nudges_write else R.string.nudges_rewrite)) }
            if (n.contactId != null) TextButton(onClick = onOpen) { Text(stringResource(R.string.nudges_open)) }
            TextButton(onClick = onDismiss, enabled = enabled) { Text(stringResource(R.string.nudges_dismiss), color = u.inkMuted) }
        }
    }
}

@Composable
private fun StandingRow(s: Standing, onClick: () -> Unit) {
    val u = Zuri.town
    val last = s.lastAtMillis?.let { DateUtils.getRelativeTimeSpanString(it).toString() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glass(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Face(36.dp, skinFor(s.contactId)) { Text(s.name.take(1).uppercase(), style = MaterialTheme.typography.labelLarge, color = androidx.compose.ui.graphics.Color.White) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleSmall, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            (s.reason ?: last?.let { stringResource(R.string.nudges_last, it) })?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = u.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        TownChip(stringResource(if (s.trend == Trend.DECLINING) R.string.nudges_cooling else R.string.nudges_quiet, s.score), if (s.score < 40) u.coral else u.marigold)
    }
}
