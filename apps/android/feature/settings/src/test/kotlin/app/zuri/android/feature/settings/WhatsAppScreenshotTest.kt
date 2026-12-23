package app.zuri.android.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.zuri.android.core.ui.theme.ZuriTheme
import app.zuri.android.domain.cloud.LinkState
import app.zuri.android.domain.cloud.WhatsAppResult
import app.zuri.android.domain.cloud.WhatsAppStatus
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WhatsAppScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        compose.setContent { ZuriTheme(darkTheme = dark) { app.zuri.android.core.ui.town.TownBackground { content() } } }
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private val idle = WhatsAppViewModel.Ui()

    @Composable private fun screen(status: WhatsAppStatus?, ui: WhatsAppViewModel.Ui = idle, signedIn: Boolean = true) =
        WhatsAppContent(signedIn, status, ui, now = 1_000_000)

    @Test fun firstLink() = shot("whatsapp_new_light", false) { screen(WhatsAppStatus(LinkState.OFF)) }
    @Test fun code() = shot("whatsapp_code_light", false) { screen(WhatsAppStatus(LinkState.CODE, code = "K7MN-4QRT", codeExpiresAtMillis = 1_240_000)) }
    @Test fun connected() = shot("whatsapp_connected_dark", true) { screen(WhatsAppStatus(LinkState.CONNECTED, phone = "260970000000", lastConnectedAtMillis = 900_000)) }
    @Test fun dropped() = shot("whatsapp_dropped_light", false) {
        screen(WhatsAppStatus(LinkState.ERROR, lastConnectedAtMillis = 900_000), WhatsAppViewModel.Ui(problem = WhatsAppResult.ServerOutOfDate))
    }
    @Test fun signedOut() = shot("whatsapp_signin_dark", true) { screen(null, signedIn = false) }
    @Test fun banner() = shot("whatsapp_banner_light", false) {
        Column { WhatsAppBannerContent(WhatsAppStatus(LinkState.OFF, lastConnectedAtMillis = 1), {}) }
    }

    @Test fun notices() = shot("notices_light", false) {
        NoticesContent(
            app.zuri.android.domain.business.Loaded.Ok(
                listOf(
                    app.zuri.android.domain.cloud.Notice("1", "billing", "Your trial ends in 3 days", "Renew to keep drafting replies.", false, null, null),
                    app.zuri.android.domain.cloud.Notice("2", "relationship_alert", "Time to catch up", "It has been a while.", true, null, "Mutale Banda"),
                ),
            ),
        )
    }

    @Test fun onlyFullInternationalNumbersAreAccepted() {
        assertThat(validNumber("260970000000")).isTrue()
        assertThat(validNumber("0970000000")).isFalse()
        assertThat(validNumber("97000")).isFalse()
    }
}
