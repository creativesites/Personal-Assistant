package app.zuri.android.engine.sync

import app.zuri.android.domain.cloud.LinkState
import app.zuri.android.domain.cloud.WhatsAppStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class WhatsAppStatusParseTest {
    private fun parse(s: String) = parseWhatsAppStatus(Json.parseToJsonElement(s))

    @Test fun neverLinked() {
        val s = parse("""{"connected":false,"status":"disconnected"}""")
        assertThat(s.state).isEqualTo(LinkState.OFF)
        assertThat(s.everLinked).isFalse()
        assertThat(s.dropped).isFalse()
    }

    @Test fun pairingCode() {
        val s = parse("""{"status":"link_code_pending","linkCode":"ABCD-EFGH","linkCodeExpiresAt":"2026-01-02T10:00:00.000Z","qrCode":null}""")
        assertThat(s.state).isEqualTo(LinkState.CODE)
        assertThat(s.code).isEqualTo("ABCD-EFGH")
        assertThat(s.codeExpiresAtMillis).isEqualTo(1_767_348_000_000L)
    }

    @Test fun aPairingWithNoCodeYetIsStillConnecting() {
        assertThat(parse("""{"status":"link_code_pending","linkCode":null}""").state).isEqualTo(LinkState.CONNECTING)
    }

    @Test fun aDroppedLinkIsReported() {
        val s = parse("""{"status":"reconnecting","phone":"260970000000","lastConnectedAt":"2026-01-02T10:00:00.000Z"}""")
        assertThat(s.state).isEqualTo(LinkState.RECONNECTING)
        assertThat(s.dropped).isTrue()
    }

    @Test fun aLinkTheOwnerTurnedOffIsNotAFault() {
        val s = WhatsAppStatus(LinkState.OFF, lastConnectedAtMillis = 1, pausedByOwner = true)
        assertThat(s.dropped).isFalse()
    }

    @Test fun connectedIsNotDropped() {
        assertThat(parse("""{"status":"connected","lastConnectedAt":"2026-01-02T10:00:00.000Z"}""").dropped).isFalse()
    }

    @Test fun theServersOwnWordsAreShown() {
        assertThat(serverMessage("""{"error":"WhatsApp service unavailable"}""")).isEqualTo("WhatsApp service unavailable")
        assertThat(serverMessage("<html>")).isNull()
    }
}
