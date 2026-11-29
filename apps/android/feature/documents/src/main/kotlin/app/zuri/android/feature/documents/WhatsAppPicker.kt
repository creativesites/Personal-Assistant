package app.zuri.android.feature.documents

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.cloud.WhatsAppContact

/**
 * Pick a WhatsApp contact: recent chats first, search by any name or number. Every contact synced
 * from your WhatsApp is here, not only Studio customers.
 */
@Composable
internal fun WhatsAppPicker(results: List<WhatsAppContact>, onSearch: (String) -> Unit, onPick: (WhatsAppContact) -> Unit, max: Int = 8) {
    val u = Zuri.universe
    var q by remember { mutableStateOf("") }
    LaunchedEffect(q) { onSearch(q) }
    Column {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.wa_search)) }, singleLine = true,
            shape = RoundedCornerShape(16.dp), leadingIcon = { Icon(Icons.Rounded.Search, null) })
        if (q.isBlank() && results.isNotEmpty()) Text(stringResource(R.string.wa_recent), style = MaterialTheme.typography.labelSmall, color = u.inkMuted, modifier = Modifier.padding(top = 8.dp))
        if (q.isNotBlank() && results.isEmpty()) Text(stringResource(R.string.wa_none), style = MaterialTheme.typography.bodySmall, color = u.inkSoft, modifier = Modifier.padding(top = 8.dp))
        results.take(max).forEach { c -> WhatsAppRow(c) { onPick(c) } }
    }
}

@Composable
internal fun WhatsAppRow(c: WhatsAppContact, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val u = Zuri.universe
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).glass(RoundedCornerShape(16.dp)).tiltClickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Orb(36.dp, skinFor(c.id), label = initialOf(c.name))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.bodyLarge, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            c.phone?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = u.inkMuted) }
        }
        trailing?.invoke()
    }
}
