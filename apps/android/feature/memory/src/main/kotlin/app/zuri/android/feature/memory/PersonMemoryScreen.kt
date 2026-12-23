package app.zuri.android.feature.memory

import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.DetailTopBar
import app.zuri.android.core.ui.theme.FolkSkin
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.town.LoadingOrb
import app.zuri.android.core.ui.town.TownSpot
import app.zuri.android.core.ui.town.TownPath
import app.zuri.android.core.ui.town.SpotShape
import app.zuri.android.core.ui.town.Village
import app.zuri.android.core.ui.town.villageAngle
import app.zuri.android.core.ui.town.glass
import app.zuri.android.domain.memory.HubMemory

/**
 * Everything Zuri knows about one person, as their own little system: they are the planet, each
 * memory a moon (owed promises pulse), with what's coming up and the full list below.
 */
@Composable
fun PersonMemoryRoute(onBack: () -> Unit, onOpenChat: (String) -> Unit, vm: PersonMemoryViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.reload() }
    val u = Zuri.town
    var picked by remember { mutableStateOf<HubMemory?>(null) }
    val name = vm.name ?: (ui as? HubUi.Ready)?.value?.memories?.firstNotNullOfOrNull { it.contactName } ?: ""
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(name.ifBlank { stringResource(R.string.hub_person) }, onBack, subtitle = stringResource(R.string.hub_person_s))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            when (val s = ui) {
                HubUi.Loading -> LoadingOrb(stringResource(R.string.hub_loading))
                HubUi.NotConnected -> Text(stringResource(R.string.hub_connect_b), color = u.inkSoft, modifier = Modifier.padding(20.dp))
                is HubUi.Failed -> Text(s.message, color = u.coral, modifier = Modifier.padding(20.dp))
                is HubUi.Ready -> {
                    val mems = s.value.memories
                    val moons = mems.take(12).mapIndexed { i, m ->
                        val c = kindColor(m.kind)
                        TownSpot(m.source + ":" + m.id, FolkSkin(c.copy(alpha = 1f), c, c.copy(red = c.red * 0.4f, green = c.green * 0.4f, blue = c.blue * 0.4f)),
                            if (m.owed) 22.dp else 16.dp, (if (i % 2 == 0) 104 else 140).dp, villageAngle(i), pulse = m.owed, shape = SpotShape.Token)
                    }
                    Village(
                        spots = moons,
                        paths = listOf(TownPath(104.dp, u.brook.copy(alpha = 0.4f)), TownPath(140.dp, u.primary.copy(alpha = 0.35f), dashed = true)),
                        center = skinFor(vm.contactId), centerSize = 56.dp, centerShape = SpotShape.House, centerLabel = name.substringBefore(' '), height = 300.dp,
                        description = stringResource(R.string.hub_person_orbit, mems.size),
                        onSpot = { key -> picked = mems.firstOrNull { it.source + ":" + it.id == key } },
                    )
                    val owed = mems.count { it.owed }
                    if (owed > 0) Text(stringResource(R.string.hub_owed, owed), style = MaterialTheme.typography.titleMedium, color = u.marigold, modifier = Modifier.padding(horizontal = 20.dp))
                    if (s.value.upcoming.isNotEmpty()) {
                        Text(stringResource(R.string.hub_upcoming), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 14.dp))
                        s.value.upcoming.forEach { e ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp).glass(RoundedCornerShape(16.dp)).padding(12.dp)) {
                                Text(e.title, style = MaterialTheme.typography.bodyLarge, color = u.ink, modifier = Modifier.weight(1f))
                                Text(e.at?.take(16)?.replace('T', ' ') ?: "", style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                            }
                        }
                    }
                    Text(stringResource(R.string.hub_everything), style = MaterialTheme.typography.labelLarge, color = u.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 14.dp))
                    mems.forEachIndexed { i, m -> MemoryRow(m, i) { picked = m } }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
    picked?.let { m -> ActionSheet(m, vm, onOpenChat, { _, _ -> }) { picked = null } }
}
