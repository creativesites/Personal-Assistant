package app.zuri.android.core.ui.components

import androidx.compose.foundation.layout.size

import androidx.compose.ui.graphics.Color

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri

/** An honest empty state: what is missing, why, and (optionally) the one next step. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // A badge for what's missing, with Pip perched beside it (spec §2.6: honest empty states).
        androidx.compose.foundation.layout.Box(Modifier.width(120.dp), contentAlignment = Alignment.Center) {
            app.zuri.android.core.ui.town.Face(68.dp, app.zuri.android.core.ui.theme.PipSkin) {
                androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.padding(bottom = 4.dp).size(30.dp))
            }
            app.zuri.android.core.ui.town.Pip(44.dp, Modifier.align(Alignment.TopEnd).offset(y = (-14).dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Zuri.colors.muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}
