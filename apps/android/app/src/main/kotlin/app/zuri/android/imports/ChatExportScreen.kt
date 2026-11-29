package app.zuri.android.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.zuri.android.R
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.GhostButton
import app.zuri.android.core.ui.universe.LaunchButton
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.capture.ChatExportImporter
import app.zuri.android.domain.capture.ChatExportParse
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** A WhatsApp "Export chat" shared to Zuri: which chat, which sender is you, then import the history. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ChatExportScreen(parsed: ChatExportParse, importer: ChatExportImporter, onOpenZuri: () -> Unit, onDone: () -> Unit) {
    val u = Zuri.universe
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(parsed.chatName ?: parsed.senders.firstOrNull { it.length > 1 } ?: "") }
    var me by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Result<Int>?>(null) }
    val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
    fun day(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(fmt)
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(R.string.export_title), onDone)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Column(Modifier.fillMaxWidth().deepCard(RoundedCornerShape(24.dp)).padding(16.dp)) {
                Text(stringResource(R.string.export_found, parsed.messages.size), style = MaterialTheme.typography.titleMedium, color = u.ink)
                if (parsed.messages.isNotEmpty()) Text(day(parsed.messages.first().sentAt) + " – " + day(parsed.messages.last().sentAt), style = MaterialTheme.typography.bodyMedium, color = u.inkSoft)
                Text(stringResource(R.string.export_media, parsed.messages.count { it.media }), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
            }
            Text(stringResource(R.string.export_chat), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 14.dp))
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
            Text(stringResource(R.string.export_chat_s), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
            Text(stringResource(R.string.export_who), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(top = 14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                parsed.senders.forEach { s ->
                    Text(s, color = if (me == s) u.aurora else u.ink, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.glass(RoundedCornerShape(16.dp)).tiltClickable { me = s }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
            result?.let { r ->
                r.onSuccess { n -> Text(stringResource(R.string.export_done, n, name), style = MaterialTheme.typography.titleMedium, color = u.aurora, modifier = Modifier.padding(top = 16.dp)) }
                    .onFailure { Text(it.message ?: "", color = u.ember, modifier = Modifier.padding(top = 16.dp)) }
            }
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (result?.isSuccess == true) {
                GhostButton(stringResource(R.string.meeting_done), onDone, Modifier.weight(1f))
                LaunchButton(stringResource(R.string.meeting_open_zuri), onOpenZuri, Modifier.weight(1f), height = 50.dp)
            } else LaunchButton(stringResource(R.string.export_go), {
                busy = true
                scope.launch { result = importer.import(name, parsed, me); busy = false }
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && me != null && parsed.messages.isNotEmpty(), loading = busy, height = 52.dp)
        }
    }
}
