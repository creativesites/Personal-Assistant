package app.zuri.android.engine.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NextMoveParseTest {
    @Test fun splitsTheThreeLines() {
        val m = parseNextMove("MOVE: Send the revised quote today\nWHY: She asked twice and the deal closes Friday.\nMESSAGE: \"Hi Natasha, here's the updated quote 👍\"", 1)
        assertThat(m.move).isEqualTo("Send the revised quote today")
        assertThat(m.why).isEqualTo("She asked twice and the deal closes Friday.")
        assertThat(m.message).isEqualTo("Hi Natasha, here's the updated quote 👍")
    }

    @Test fun toleratesMarkdownAndActionTags() {
        val m = parseNextMove("**MOVE:** Call him\n**WHY:** quiet for 3 weeks [ACTION: reminder | x]\n**MESSAGE:** Hey, quick call?", 1)
        assertThat(m.move).isEqualTo("Call him")
        assertThat(m.why).isEqualTo("quiet for 3 weeks")
        assertThat(m.message).isEqualTo("Hey, quick call?")
    }

    @Test fun freeTextBecomesTheMove() {
        val m = parseNextMove("Give them a call this week.", 1)
        assertThat(m.move).isEqualTo("Give them a call this week.")
        assertThat(m.message).isNull()
    }
}
