package app.zuri.android.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.core.ui.universe.SpaceBackground
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app lock, which is the Ignition screen, in both skies and on a short phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class LockScreenScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean) {
        compose.setContent { ZuriTheme(darkTheme = dark) { SpaceBackground { LockScreen(onUnlock = {}) } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun lockDark() = shot("lock_dark", true)
    @Test fun lockLight() = shot("lock_light", false)

    @Config(qualifiers = "w360dp-h640dp-xhdpi", application = android.app.Application::class)
    @Test fun lockSmallDark() = shot("lock_small_dark", true)
}
