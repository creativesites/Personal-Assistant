package app.zuri.android.feature.today

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.zuri.android.core.ui.components.EmptyState
import app.zuri.android.core.ui.components.IconChip
import app.zuri.android.core.ui.components.SectionHeader
import app.zuri.android.core.ui.components.Tone
import app.zuri.android.core.ui.components.ZuriListGroup
import app.zuri.android.core.ui.components.ZuriListRow
import app.zuri.android.core.ui.theme.Zuri
import app.zuri.android.domain.capture.CaptureHealth
import app.zuri.android.domain.memory.MemoryItem
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.ui.res.pluralStringResource
import app.zuri.android.domain.inbox.ConversationId
import app.zuri.android.domain.inbox.Mood
import app.zuri.android.domain.inbox.WaitingChat

@Composable
fun TodayRoute(
    onOpenPrivacy: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenMemory: () -> Unit = {},
    onOpenConversation: (ConversationId) -> Unit = {},
    onOpenTown: (() -> Unit)? = null,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    // Re-check relationships and resolve missions the owner has already acted on.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { viewModel.refreshMissions(); onPauseOrDispose { } }
    TodayContent(
        state, onOpenPrivacy, onOpenSources, onOpenMemory = onOpenMemory, onOpenConversation = onOpenConversation,
        onMissionDone = viewModel::done, onMissionSkip = viewModel::skip, photos = photos, onOpenTown = onOpenTown,
    )
}

/**
 * P01 Today, in the Universe: the day as an orrery (your sun inside a tilted 24-hour ring, "now" a
 * comet at the front, what's coming as moons), three stat planets, missions in depth, the people
 * waiting on you on a curved carousel, and everything you owe on one glowing rail.
 */
@Composable
fun TodayContent(
    state: TodayState,
    onOpenPrivacy: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMemory: () -> Unit = {},
    onOpenConversation: (ConversationId) -> Unit = {},
    onMissionDone: (app.zuri.android.domain.people.Mission) -> Unit = {},
    onMissionSkip: (app.zuri.android.domain.people.Mission) -> Unit = {},
    photos: Map<String, androidx.compose.ui.graphics.ImageBitmap> = emptyMap(),
    /** Opens Zuri Town; the card is left out when there is no town to open. */
    onOpenTown: (() -> Unit)? = null,
) {
    val u = Zuri.universe
    val greeting = stringResource(
        when (state.dayPart) { DayPart.Morning -> R.string.today_morning; DayPart.Afternoon -> R.string.today_afternoon; DayPart.Evening -> R.string.today_evening },
    )
    val now = if (state.nowMillis > 0) state.nowMillis else androidx.compose.runtime.remember { System.currentTimeMillis() }
    val ahead = androidx.compose.runtime.remember(state.promises, state.upcoming) {
        (state.promises + state.upcoming).sortedWith(compareBy(nullsLast()) { it.dueAtMillis })
    }
    val moons = ahead.filter { it.dueAtMillis != null && it.dueAtMillis!! in now..(now + 24L * 60 * 60 * 1000) }.map {
        OrreryMoon(it.dueAtMillis!!, it.personName.ifBlank { it.text }, if (it.kind == app.zuri.android.domain.memory.MemoryKind.EVENT) u.sun else u.star)
    }
    val nowText = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).let { "%02d:%02d".format(it.hour, it.minute) }
    val orreryDescription = stringResource(R.string.today_orrery_desc, nowText) + " " +
        pluralStringResource(R.plurals.today_orrery_ahead, moons.size, moons.size)

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                app.zuri.android.core.ui.universe.Eyebrow(state.dateLabel, Modifier.weight(1f))
                if (state.capture == CaptureHealth.LISTENING) app.zuri.android.core.ui.universe.LivePill(stringResource(R.string.today_live))
            }
            app.zuri.android.core.ui.universe.ScreenTitle(greeting)
        }
        DayOrrery(state.dayPart, now, moons, orreryDescription)
        StatPlanets(state.waiting.size, state.promises.size, state.upcoming.size)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 10.dp))
        if (onOpenTown != null) TownCard(state.waiting.size, onOpenTown, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (state.missions.isNotEmpty() || state.tally.total > 0) {
            MissionsDeck(state.missions, state.tally, onOpen = { onOpenConversation(it.conversationId) }, onDone = onMissionDone, onSkip = onMissionSkip)
        }
        if (ahead.isEmpty() && state.waiting.isEmpty() && state.missions.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.WbSunny,
                title = stringResource(R.string.today_empty_title),
                body = stringResource(if (state.capture == CaptureHealth.LISTENING) R.string.today_empty_body_listening else R.string.today_empty_body),
            )
        }
        if (state.waiting.isNotEmpty()) {
            SectionHeader(stringResource(R.string.today_waiting))
            WaitingCarousel(state.waiting, photos) { onOpenConversation(it.id) }
        }
        if (ahead.isNotEmpty()) {
            SectionHeader(stringResource(R.string.today_ahead), action = stringResource(R.string.today_all), onAction = onOpenMemory)
            CommitmentRail(ahead, now) { onOpenMemory() }
        }
        SectionHeader(stringResource(R.string.today_what_now))
        ZuriListGroup(rows = listOf(
            {
                val (t, sub, tone) = when (state.capture) {
                    CaptureHealth.LISTENING -> Triple(R.string.today_sources_on_t, R.string.today_sources_on_s, Tone.Ok)
                    CaptureHealth.NEEDS_ACCESS, CaptureHealth.DISCONNECTED -> Triple(R.string.today_sources_warn_t, R.string.today_sources_warn_s, Tone.Warn)
                    CaptureHealth.OFF -> Triple(R.string.today_sources_t, R.string.today_sources_s, Tone.Neutral)
                }
                ZuriListRow(
                    title = stringResource(t),
                    supporting = if (state.capture == CaptureHealth.LISTENING) stringResource(sub, state.capturedToday) else stringResource(sub),
                    leading = { IconChip(if (state.capture == CaptureHealth.OFF) Icons.Rounded.SensorsOff else Icons.Rounded.Sensors, tone = tone) },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Zuri.colors.muted) },
                    onClick = onOpenSources,
                )
            },
            {
                ZuriListRow(
                    title = stringResource(R.string.today_privacy_t), supporting = stringResource(R.string.today_privacy_s),
                    leading = { IconChip(Icons.Rounded.Lock, tone = Tone.Ok) },
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Zuri.colors.muted) },
                    onClick = onOpenPrivacy,
                )
            },
        ))
        androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 24.dp))
    }
}
