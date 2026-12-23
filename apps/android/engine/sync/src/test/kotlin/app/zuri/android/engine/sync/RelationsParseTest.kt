package app.zuri.android.engine.sync

import app.zuri.android.domain.cloud.Trend
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class RelationsParseTest {
    private fun json(s: String) = Json.parseToJsonElement(s)

    @Test fun nudges() {
        val n = parseNudges(json("""{"suggestions":[{"id":"a","suggestionType":"check_in","title":"Say hi","body":null,"draftMessage":"Hey!",
            "contact":{"id":"c1","name":"Mutale"}},{"title":"no id"}]}"""))
        assertThat(n).hasSize(1)
        assertThat(n[0].draft).isEqualTo("Hey!")
        assertThat(n[0].contactId).isEqualTo("c1")
        assertThat(n[0].body).isNull()
    }

    @Test fun standingsSkipAnyoneWithoutAScore() {
        val s = parseStandings(json("""{"relationships":[{"id":"c1","name":"Chanda","healthScore":35,"healthTrend":"declining",
            "lastInteractionAt":"2026-01-02T10:00:00.000Z"},{"id":"c2","name":"Luyando","healthScore":null}]}"""))
        assertThat(s).hasSize(1)
        assertThat(s[0].trend).isEqualTo(Trend.DECLINING)
        assertThat(s[0].slipping).isTrue()
        assertThat(s[0].lastAtMillis).isEqualTo(1_767_348_000_000L)
    }

    @Test fun notices() {
        val n = parseNotices(json("""{"notifications":[{"id":"n1","type":"billing","title":"Plan","body":"Ends soon","read":false,"createdAt":"bad"}]}"""))
        assertThat(n.single().read).isFalse()
        assertThat(n.single().atMillis).isNull()
    }
}
