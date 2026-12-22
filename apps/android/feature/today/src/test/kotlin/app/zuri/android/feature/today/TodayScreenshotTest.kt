package app.zuri.android.feature.today

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import com.github.takahirom.roborazzi.captureRoboImage
import app.zuri.android.domain.capture.CaptureHealth
import app.zuri.android.domain.inbox.ConversationId
import app.zuri.android.domain.inbox.MessageId
import app.zuri.android.domain.inbox.Mood
import app.zuri.android.domain.inbox.WaitingChat
import app.zuri.android.domain.memory.MemoryId
import app.zuri.android.domain.memory.MemoryItem
import app.zuri.android.domain.memory.MemoryKind
import app.zuri.android.domain.memory.MemoryReview
import app.zuri.android.domain.memory.MemoryStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class TodayScreenshotTest {
    @get:Rule val compose = createComposeRule()
    // 24 Nov 2026 09:40 in the test's zone: a fixed "now" keeps the orrery's comet still.
    private val now = java.time.ZonedDateTime.of(2026, 11, 24, 9, 40, 0, 0, java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val state = TodayState(DayPart.Morning, "Tuesday, 24 November", "Personal", nowMillis = now)
    private val hour = 60L * 60 * 1000

    private fun item(n: Int, kind: MemoryKind, text: String, person: String, due: Long?) = MemoryItem(
        MemoryId("m$n"), kind, text, person, ConversationId("c$n"), MessageId("x$n"), text, now - 2 * hour,
        due, null, true, 0.9f, app.zuri.android.domain.memory.MemoryOrigin.MODEL, MemoryStatus.OPEN, MemoryReview.CONFIRMED, now - hour,
    )

    // Invented people and plans (never real chats).
    private val busy = state.copy(
        capture = CaptureHealth.LISTENING, capturedToday = 31,
        waiting = listOf(
            WaitingChat(ConversationId("w1"), "Thandiwe", "Are we still on for Saturday? I need to tell the others", null, now - 3 * hour, 1, null),
            WaitingChat(ConversationId("w2"), "Mutale", "Ok", null, now - 5 * hour, 0, Mood.TENSE),
            WaitingChat(ConversationId("w3"), "Kabwe Studio", "Sent the invoice yesterday, did it come through?", null, now - 26 * hour, 1, null),
        ),
        promises = listOf(
            item(1, MemoryKind.MY_PROMISE, "Send the venue photos", "Thandiwe", now + 3 * hour),
            item(2, MemoryKind.REQUEST_TO_ME, "Review the logo draft", "Kabwe Studio", now - 20 * hour),
        ),
        upcoming = listOf(item(3, MemoryKind.EVENT, "Lunch at Latitude 15", "Mutale", now + 4 * hour)),
    )

    private fun shot(name: String, dark: Boolean, s: TodayState = state) {
        compose.setContent { ZuriTheme(darkTheme = dark) { app.zuri.android.core.ui.universe.SpaceBackground { TodayContent(s, {}, {}, onOpenTown = {}) } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun firstDayLight() = shot("today_first_day_light", false)
    @Test fun firstDayDark() = shot("today_first_day_dark", true)
    @Test fun busyDark() = shot("today_busy_dark", true, busy)
    @Test fun busyLight() = shot("today_busy_light", false, busy)
    @Test fun listeningDark() = shot("today_listening_dark", true, state.copy(capture = CaptureHealth.LISTENING, capturedToday = 14))
}
