package app.zuri.android.feature.people

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.town.TownBackground
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.cloud.Nudge
import app.zuri.android.domain.cloud.Standing
import app.zuri.android.domain.cloud.Trend
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class NudgesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val state = NudgesViewModel.State(
        nudges = Loaded.Ok(listOf(Nudge("n1", "check_in", "It's been three weeks", "You usually catch up on Fridays.", "Hey Mutale! How did the move go?", "c1", "Mutale Banda"))),
        standings = Loaded.Ok(
            listOf(
                Standing("c2", "Chanda Phiri", 32, Trend.DECLINING, "Replies have slowed down", null),
                Standing("c3", "Luyando M.", 61, Trend.DECLINING, null, null),
                Standing("c4", "Happy and close", 90, Trend.STABLE, null, null),
            ),
        ),
    )

    private fun shot(name: String, dark: Boolean, state: NudgesViewModel.State) {
        compose.setContent { ZuriTheme(darkTheme = dark) { TownBackground { NudgesContent(state) } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun nudgesLight() = shot("nudges_light", false, state)
    @Test fun nudgesDark() = shot("nudges_dark", true, state)
    @Test fun nobody() = shot("nudges_empty_light", false, NudgesViewModel.State(nudges = Loaded.Ok(emptyList()), standings = Loaded.Ok(emptyList())))
}
