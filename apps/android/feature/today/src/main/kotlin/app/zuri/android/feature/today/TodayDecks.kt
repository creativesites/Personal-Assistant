package app.zuri.android.feature.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.core.ui.theme.initialOf
import app.zuri.android.core.ui.theme.skinFor
import app.zuri.android.core.ui.universe.Orb
import app.zuri.android.core.ui.universe.PulseRing
import app.zuri.android.core.ui.universe.UChip
import app.zuri.android.core.ui.universe.deepCard
import app.zuri.android.core.ui.universe.glass
import app.zuri.android.core.ui.universe.loop
import app.zuri.android.core.ui.universe.rise
import app.zuri.android.core.ui.universe.tiltClickable
import app.zuri.android.domain.inbox.Mood
import app.zuri.android.domain.inbox.WaitingChat
import app.zuri.android.domain.memory.MemoryItem
import app.zuri.android.domain.memory.MemoryKind
import kotlin.math.abs

/** Three small planets under the orrery: who's waiting, what you owe, what's coming. */
@Composable
internal fun StatPlanets(waiting: Int, commitments: Int, events: Int, modifier: Modifier = Modifier) {
    val u = Zuri.universe
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatPlanet(waiting, stringResource(R.string.today_stat_waiting), u.ion, 0, Modifier.weight(1f))
        StatPlanet(commitments, stringResource(R.string.today_stat_commitments), u.star, 1, Modifier.weight(1f))
        StatPlanet(events, stringResource(R.string.today_stat_events), u.sun, 2, Modifier.weight(1f))
    }
}

@Composable
private fun StatPlanet(value: Int, label: String, color: Color, index: Int, modifier: Modifier) {
    val u = Zuri.universe
    val float by loop(5200 + index * 700, pingPong = true, rest = 0.5f, label = "stat$index")
    Column(
        modifier.rise(index).graphicsLayer { translationY = (float - 0.5f) * 5.dp.toPx() }
            .glass(RoundedCornerShape(22.dp)).padding(vertical = 12.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(44.dp)) {
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center, size.minDimension / 2))
                drawCircle(color.copy(alpha = 0.55f), size.minDimension * 0.36f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = u.ink)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = u.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * People waiting on a reply, as a carousel of cards on a curved track: the card in the middle faces
 * you, the ones either side turn away into the distance. Each person's planet pulses when they
 * asked you something.
 */
@Composable
internal fun WaitingCarousel(chats: List<WaitingChat>, photos: Map<String, ImageBitmap>, onOpen: (WaitingChat) -> Unit) {
    val u = Zuri.universe
    val ls = rememberLazyListState()
    LazyRow(
        state = ls,
        contentPadding = PaddingValues(horizontal = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(ls),
        modifier = Modifier.fillMaxWidth().height(208.dp),
    ) {
        itemsIndexed(chats, key = { _, c -> c.id.value }) { i, chat ->
            Column(
                Modifier.width(220.dp).fillMaxHeight().padding(vertical = 8.dp)
                    .graphicsLayer {
                        val info = ls.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.index == i }
                        val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val span = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1).toFloat()
                        val d = item?.let { ((it.offset + it.size / 2f) - mid) / span }?.coerceIn(-1f, 1f) ?: 0f
                        cameraDistance = 14 * density
                        rotationY = -d * 42f
                        translationY = abs(d) * 14.dp.toPx()
                        val s = 1f - abs(d) * 0.14f; scaleX = s; scaleY = s
                        alpha = 1f - abs(d) * 0.4f
                    }
                    .rise(i)
                    .deepCard(RoundedCornerShape(26.dp))
                    .tiltClickable { onOpen(chat) }
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        if (chat.questions > 0) PulseRing(58.dp, if (chat.mood == Mood.TENSE) u.ember else u.ion)
                        val photo = photos[chat.id.value]
                        if (photo != null) Image(photo, null, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                        else Orb(44.dp, skinFor(chat.id.value), label = initialOf(chat.title))
                    }
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(chat.title, style = MaterialTheme.typography.titleMedium, color = u.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sinceLabel(chat.waitingSinceMillis), style = MaterialTheme.typography.labelSmall, color = u.inkMuted)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    chat.lastText ?: stringResource(R.string.today_waiting_media),
                    style = MaterialTheme.typography.bodyMedium, color = u.inkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (chat.questions > 0) UChip(pluralStringResource(R.plurals.today_waiting_questions, chat.questions, chat.questions), u.ion)
                    if (chat.mood == Mood.TENSE) UChip(stringResource(R.string.today_waiting_tense), u.ember)
                    if (chat.mood == Mood.LOW) UChip(stringResource(R.string.today_waiting_low), u.nebula)
                }
            }
        }
    }
}

/**
 * What's ahead (promises, requests, events) on one glowing rail, soonest first. Each stop is a
 * node on the rail; overdue ones burn ember.
 */
@Composable
internal fun CommitmentRail(items: List<MemoryItem>, nowMillis: Long, onOpen: (MemoryItem) -> Unit) {
    val u = Zuri.universe
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        items.forEachIndexed { i, item ->
            val overdue = item.dueAtMillis != null && item.dueAtMillis!! < nowMillis && item.kind != MemoryKind.EVENT
            val color = when {
                overdue -> u.ember
                item.kind == MemoryKind.EVENT -> u.sun
                item.kind == MemoryKind.REQUEST_TO_ME -> u.ion
                else -> u.star
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).rise(i)) {
                Canvas(Modifier.width(26.dp).fillMaxHeight()) {
                    val x = size.width / 2
                    val node = 22.dp.toPx()
                    if (i > 0) drawLine(u.nebula.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, node), 2.dp.toPx())
                    if (i < items.lastIndex) drawLine(u.nebula.copy(alpha = 0.45f), Offset(x, node), Offset(x, size.height), 2.dp.toPx())
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.6f), Color.Transparent), Offset(x, node), 11.dp.toPx()), 11.dp.toPx(), Offset(x, node))
                    drawCircle(color, 4.5.dp.toPx(), Offset(x, node))
                }
                Column(
                    Modifier.weight(1f).padding(start = 6.dp, bottom = 10.dp)
                        .glass(RoundedCornerShape(20.dp)).tiltClickable { onOpen(item) }.padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UChip(
                            stringResource(
                                when {
                                    overdue -> R.string.today_overdue
                                    item.kind == MemoryKind.EVENT -> R.string.today_kind_event
                                    item.kind == MemoryKind.REQUEST_TO_ME -> R.string.today_kind_request
                                    else -> R.string.today_kind_promise
                                },
                            ),
                            color,
                        )
                        Spacer(Modifier.weight(1f))
                        dueLabel(item)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = if (overdue) u.ember else u.inkMuted) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.text, style = MaterialTheme.typography.bodyLarge, color = u.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.personName.isNotBlank()) Text(item.personName, style = MaterialTheme.typography.labelMedium, color = u.inkSoft)
                }
            }
        }
    }
}

private fun dueLabel(item: MemoryItem): String? = item.dueAtMillis?.let {
    java.time.format.DateTimeFormatter.ofPattern(if (item.dueHasTime) "EEE d MMM, HH:mm" else "EEE d MMM", java.util.Locale.getDefault())
        .format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
} ?: item.dueText

private fun sinceLabel(millis: Long): String =
    java.time.format.DateTimeFormatter.ofPattern("EEE HH:mm", java.util.Locale.getDefault())
        .format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()))
