package app.zuri.android.feature.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.CoreSkin
import app.zuri.android.core.ui.theme.PlanetSkin
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.universe.LivePill
import app.zuri.android.core.ui.universe.OrbitBody
import app.zuri.android.core.ui.universe.OrbitRing
import app.zuri.android.core.ui.universe.OrbitSystem
import app.zuri.android.core.ui.universe.StatPlanet
import app.zuri.android.core.ui.universe.UniverseHeader
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.memory.HubMemory

/** A memory's moon: its kind colour, lit like every other orb. */
@Composable
internal fun kindSkin(kind: String): PlanetSkin {
    val c = kindColor(kind)
    return PlanetSkin(Color.White.copy(alpha = 0.9f), c, Color(c.red * 0.35f, c.green * 0.35f, c.blue * 0.35f))
}

/**
 * The memory hub's header, in the Universe style every other hub uses: an eyebrow, the big title
 * and a live pill saying whether anything is waiting to be checked ([toCheck] null while loading).
 */
@Composable
fun MemoryHubHeader(onBack: () -> Unit, toCheck: Int?, modifier: Modifier = Modifier) {
    val u = Zuri.universe
    UniverseHeader(
        eyebrow = stringResource(R.string.hub_eyebrow),
        title = stringResource(R.string.hub_title),
        onBack = onBack,
        modifier = modifier,
        trailing = {
            when {
                toCheck == null -> Unit
                toCheck > 0 -> LivePill(pluralStringResource(R.plurals.hub_pill_check, toCheck, toCheck), color = u.ion)
                else -> LivePill(stringResource(R.string.hub_pill_clear), color = u.aurora)
            }
        },
    )
}

/**
 * The memory core: Zuri's core with the most recent memories orbiting it as moons in their kind's
 * colour (promises still owed pulse), then the streak / to-check / owed counts and where phone
 * memories live. Tapping a moon opens that memory.
 */
@Composable
fun MemoryCore(
    feed: List<HubMemory>,
    streak: Int,
    toCheck: Int,
    cloudSync: Boolean?,
    onPick: (HubMemory) -> Unit,
    onSync: () -> Unit,
    onLocal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = Zuri.universe
    val shown = feed.take(10)
    val moons = shown.mapIndexed { i, m ->
        OrbitBody(
            key = m.source + ":" + m.id, skin = kindSkin(m.kind), size = if (m.owed) 20.dp else 14.dp,
            radius = (if (i % 2 == 0) 96 else 128).dp, angle0 = i * (2f * Math.PI.toFloat() / shown.size.coerceAtLeast(1)),
            pulse = m.owed,
        )
    }
    Column(modifier.fillMaxWidth()) {
        OrbitSystem(
            bodies = moons,
            rings = listOf(OrbitRing(96.dp, u.ion.copy(alpha = 0.4f)), OrbitRing(128.dp, u.nebula.copy(alpha = 0.35f), dashed = true)),
            center = CoreSkin, centerSize = 58.dp, height = 200.dp, tiltDeg = 70f, periodMs = 90_000,
            description = stringResource(R.string.hub_core_desc, feed.size),
            onBody = { key -> shown.firstOrNull { it.source + ":" + it.id == key }?.let(onPick) },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatPlanet(streak, stringResource(R.string.hub_stat_streak), u.ember, 0, Modifier.weight(1f))
            StatPlanet(toCheck, stringResource(R.string.hub_stat_check), u.ion, 1, Modifier.weight(1f))
            StatPlanet(feed.count { it.owed }, stringResource(R.string.hub_stat_owed), u.star, 2, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val synced = cloudSync == true
            Row(
                Modifier.heightIn(min = 44.dp).glass(RoundedCornerShape(50)).tiltClickable(onClick = onSync).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (synced) Icons.Rounded.Cloud else Icons.Rounded.CloudOff, null, tint = if (synced) u.aurora else u.inkSoft, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (synced) R.string.hub_sync_on else R.string.hub_sync_off), style = MaterialTheme.typography.labelLarge, color = if (synced) u.aurora else u.inkSoft)
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.heightIn(min = 44.dp).tiltClickable(onClick = onLocal).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PhoneAndroid, null, tint = u.ion, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.hub_local_short), style = MaterialTheme.typography.labelLarge, color = u.ion)
            }
        }
    }
}
