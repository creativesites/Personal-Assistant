package app.zuri.android.feature.settings

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.components.EmptyState
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.town.GhostButton
import app.zuri.android.core.ui.town.LoadingOrb
import app.zuri.android.core.ui.town.deepCard
import app.zuri.android.core.ui.town.glass
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.cloud.Notice
import app.zuri.android.domain.cloud.Relations
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class NoticesViewModel @Inject constructor(private val relations: Relations) : ViewModel() {
    val state = MutableStateFlow<Loaded<List<Notice>>?>(null)

    init { load() }

    fun load() = viewModelScope.launch { state.value = relations.notices() }

    /** Marks one notice read (or all), showing it at once and then asking the server. */
    fun read(id: String?) = viewModelScope.launch {
        val now = state.value as? Loaded.Ok ?: return@launch
        state.value = Loaded.Ok(now.value.map { if (id == null || it.id == id) it.copy(read = true) else it })
        if (relations.markRead(id) != null) load()
    }
}

/** More → Notices: what the server wants the owner to know. */
@Composable
fun NoticesRoute(onBack: () -> Unit, viewModel: NoticesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    NoticesContent(state, onBack, viewModel::read, { viewModel.load() })
}

@Composable
fun NoticesContent(state: Loaded<List<Notice>>?, onBack: () -> Unit = {}, onRead: (String?) -> Unit = {}, onRetry: () -> Unit = {}) {
    val u = Zuri.town
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.notices_title), onBack, subtitle = stringResource(R.string.notices_eyebrow))
        when (state) {
            null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingOrb(stringResource(R.string.notices_loading)) }
            Loaded.NotConnected -> EmptyState(Icons.Rounded.CloudOff, stringResource(R.string.notices_signin_t), stringResource(R.string.notices_signin_b))
            is Loaded.Failed -> Column(Modifier.padding(horizontal = 20.dp)) {
                Text(state.message, style = MaterialTheme.typography.bodyMedium, color = u.coral, modifier = Modifier.padding(vertical = 8.dp))
                GhostButton(stringResource(R.string.notices_retry), onRetry, Modifier.fillMaxWidth())
            }
            is Loaded.Ok -> if (state.value.isEmpty()) {
                EmptyState(Icons.Rounded.Notifications, stringResource(R.string.notices_none_t), stringResource(R.string.notices_none_b))
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (state.value.any { !it.read }) item(key = "all") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                        TextButton(onClick = { onRead(null) }) { Text(stringResource(R.string.notices_read_all)) }
                    }
                }
                items(state.value, key = { it.id }) { n -> NoticeCard(n) { if (!n.read) onRead(n.id) } }
            }
        }
    }
}

@Composable
private fun NoticeCard(n: Notice, onClick: () -> Unit) {
    val u = Zuri.town
    val shape = RoundedCornerShape(22.dp)
    val unread = stringResource(R.string.notices_unread)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .then(if (n.read) Modifier.glass(shape) else Modifier.deepCard(shape))
            .clip(shape).clickable(role = Role.Button, onClick = onClick)
            .semantics { if (!n.read) stateDescription = unread }.padding(14.dp),
    ) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(if (n.read) u.outline else u.coral))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, style = MaterialTheme.typography.titleSmall, color = u.ink)
            if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.padding(top = 2.dp))
            val facts = listOfNotNull(n.contactName, n.atMillis?.let { DateUtils.getRelativeTimeSpanString(it).toString() })
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = u.inkMuted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
