package app.zuri.android.feature.memory

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.SpaceBackground
import app.zuri.android.domain.memory.HubMemory
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The memory hub header and core, followed by the first rows. All names are invented. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MemoryHubScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun m(id: String, kind: String, text: String, who: String?, status: String? = "open", review: String? = null) = HubMemory(
        source = "item", id = id, kind = kind, text = text, contactId = who?.lowercase(), contactName = who, confidence = 0.9,
        createdAt = "2026-11-30", status = status, pinned = id == "1", dueAt = null, review = review, conversationId = null, messageId = null,
    )

    private val feed = listOf(
        m("1", "my_promise", "Send Chanda the revised quote before Friday", "Chanda Mwila"),
        m("2", "their_promise", "Natasha will bring the cake on Saturday", "Natasha"),
        m("3", "fact", "Mum's knee surgery is on the 14th", "Mum", review = "suggested"),
        m("4", "event", "Kalulu site visit, Tuesday 10:00", "Kalulu Irrigation"),
        m("5", "request_to_me", "Bwalya asked for the photos from the wedding", "Bwalya"),
        m("6", "task", "Renew the car insurance", null, status = "done"),
        m("7", "life_event", "Mwape started a new job at Zanaco", "Mwape"),
    )

    private fun shot(name: String, dark: Boolean, toCheck: Int?, sync: Boolean) {
        compose.setContent {
            ZuriTheme(darkTheme = dark) {
                SpaceBackground {
                    Column {
                        MemoryHubHeader(onBack = {}, toCheck = toCheck)
                        if (toCheck != null) {
                            MemoryCore(feed, streak = 6, toCheck = toCheck, cloudSync = sync, onPick = {}, onSync = {}, onLocal = {})
                            feed.take(3).forEachIndexed { i, x -> MemoryRow(x, i) {} }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun hubDark() = shot("memory_hub_dark", true, toCheck = 3, sync = true)
    @Test fun hubLight() = shot("memory_hub_light", false, toCheck = 0, sync = false)
}
