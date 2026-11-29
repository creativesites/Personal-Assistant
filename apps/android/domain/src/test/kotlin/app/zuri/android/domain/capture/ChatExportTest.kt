package app.zuri.android.domain.capture

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test

/** WhatsApp export formats; every name and message here is invented. */
class ChatExportTest {
    private val z = ZoneId.of("Africa/Lusaka")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, z).toInstant().toEpochMilli()

    @Test fun androidDayFirstWithContinuationLinesAndMedia() {
        val p = ChatExport.parse(
            """
            28/11/2026, 09:14 - Messages and calls are end-to-end encrypted.
            28/11/2026, 09:15 - Chanda Mwale: Morning! Are we still on
            for Saturday?
            28/11/2026, 09:20 - Winston: Yes, 10am
            29/11/2026, 18:02 - Chanda Mwale: <Media omitted>
            """.trimIndent(), "WhatsApp Chat with Chanda Mwale.txt", z,
        )
        assertThat(p.chatName).isEqualTo("Chanda Mwale")
        assertThat(p.messages).hasSize(3)
        assertThat(p.messages[0].text).isEqualTo("Morning! Are we still on\nfor Saturday?")
        assertThat(p.messages[0].sentAt).isEqualTo(at(2026, 11, 28, 9, 15))
        assertThat(p.messages[2].media).isTrue()
        assertThat(p.senders).containsExactly("Chanda Mwale", "Winston")
    }

    @Test fun iphoneBracketsWithSeconds() {
        val p = ChatExport.parse("[03/12/2026, 14:05:22] Mutale: See you at 3\n[03/12/2026, 14:06:01] Me: 👍", null, z)
        assertThat(p.messages.map { it.sender }).containsExactly("Mutale", "Me")
        assertThat(p.messages[0].sentAt).isEqualTo(at(2026, 12, 3, 14, 5) + 22_000)
    }

    @Test fun usMonthFirstWithAmPm() {
        val p = ChatExport.parse("11/28/26, 2:05 PM - Bwalya: Sent the invoice\n11/28/26, 12:10 AM - Bwalya: Late one", null, z)
        assertThat(p.messages[0].sentAt).isEqualTo(at(2026, 11, 28, 14, 5))
        assertThat(p.messages[1].sentAt).isEqualTo(at(2026, 11, 28, 0, 10))
    }

    @Test fun recognisesAnExport() {
        assertThat(ChatExport.looksLikeExport("28/11/2026, 09:15 - A: hi\n28/11/2026, 09:16 - B: hey")).isTrue()
        assertThat(ChatExport.looksLikeExport("""{"customers": []}""")).isFalse()
    }
}
