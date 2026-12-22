package app.zuri.android.feature.town

import app.zuri.android.domain.capture.SourceKind
import app.zuri.android.domain.inbox.ConversationId
import app.zuri.android.domain.inbox.ConversationSummary
import app.zuri.android.domain.inbox.Mood
import app.zuri.android.domain.inbox.WaitingChat
import app.zuri.android.domain.people.HealthTrend
import app.zuri.android.domain.people.Mission
import app.zuri.android.domain.people.MissionKind
import app.zuri.android.domain.people.Relationship
import app.zuri.android.domain.workspace.WorkspaceId
import com.google.common.truth.Truth.assertThat
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Test

/** Invented people only. */
class TownDirectorTest {
    private val zone = ZoneOffset.UTC
    private val now = ZonedDateTime.of(2026, 11, 24, 9, 40, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour
    private val ws = WorkspaceId("personal")

    private fun person(id: String, name: String, tier: Int = 2, next: Long? = null, last: Long = now - day) =
        Relationship(ConversationId(id), ws, name, 70, HealthTrend.STABLE, tier, last, 7.0, next, "You usually talk every week.", 40)

    private fun waiting(id: String, name: String, since: Long = now - hour, questions: Int = 0, mood: Mood? = null) =
        WaitingChat(ConversationId(id), name, "Are we still on?", null, since, questions, mood)

    private fun chat(id: String, name: String, fromMe: Boolean = false, at: Long = now - hour, group: Boolean = false) =
        ConversationSummary(ConversationId(id), ws, SourceKind.entries.first(), name, group, at, "See you", null, null, fromMe, 0, 3)

    private fun input(
        waiting: List<WaitingChat> = emptyList(),
        relationships: List<Relationship> = emptyList(),
        missions: List<Mission> = emptyList(),
        chats: List<ConversationSummary> = emptyList(),
    ) = TownInput(waiting, relationships, missions, chats, "Personal")

    private val busy = input(
        waiting = listOf(waiting("t", "Thandiwe Banda", questions = 1), waiting("m", "Mum", since = now - 26 * hour)),
        relationships = listOf(person("t", "Thandiwe Banda", 2), person("m", "Mum", 1), person("b", "Bwalya", next = now - day, last = now - 19 * day), person("n", "Natasha")),
        missions = listOf(Mission("x", ConversationId("c"), ws, "Chanda", MissionKind.PROMISE_OVERDUE, "Quote", "You promised a revised quote.", now - day)),
        chats = listOf(chat("t", "Thandiwe Banda"), chat("m", "Mum"), chat("c", "Chanda", fromMe = true), chat("b", "Bwalya"), chat("n", "Natasha")),
    )

    private fun plan(i: TownInput, memory: TownDay = TownDay(), at: Long = now) = TownDirector.plan(i, memory, at, zone)

    @Test fun todaysDoorsPutQuestionsThenPromisesThenWaiting() {
        val (_, town) = plan(busy)
        assertThat(town.doors).containsExactly("t", "c", "m").inOrder()
        assertThat(town.people.first().state).isEqualTo(TownState.WAITING)
        assertThat(town.people.single { it.id == "c" }.state).isEqualTo(TownState.PROMISE)
        assertThat(town.people.single { it.id == "b" }.state).isEqualTo(TownState.QUIET)
        assertThat(town.people.single { it.id == "n" }.state).isEqualTo(TownState.FINE)
        assertThat(town.people.single { it.id == "t" }.short).isEqualTo("Thandiwe")
        assertThat(town.people.single { it.id == "m" }.note).isEqualTo("waiting since yesterday")
        assertThat(town.title).isEqualTo("Good morning")
    }

    @Test fun planningAgainChangesNothing() {
        val (first, town) = plan(busy)
        val (second, again) = plan(busy, first, now + hour)
        assertThat(second).isEqualTo(first)
        assertThat(again.doors).isEqualTo(town.doors)
    }

    @Test fun aReplyFromAnotherAppOpensTheDoorAndPlantsAFlower() {
        val (first, _) = plan(busy)
        val answered = busy.copy(
            waiting = busy.waiting.filterNot { it.id.value == "t" },
            chats = busy.chats.map { if (it.id.value == "t") it.copy(lastFromMe = true, lastMessageAtMillis = now + hour) else it },
        )
        val (second, town) = plan(answered, first, now + 2 * hour)
        assertThat(town.done).containsExactly("t")
        assertThat(town.garden).isEqualTo(1)
        assertThat(town.doors).containsExactly("t", "c", "m")
        assertThat(town.people.single { it.id == "t" }.state).isEqualTo(TownState.DONE)
        // And only once.
        assertThat(plan(answered, second, now + 3 * hour).second.garden).isEqualTo(1)
    }

    @Test fun aNewMessageAfterTheReplyWakesTheHouseAgain() {
        val memory = TownDay(date = "2026-11-24", doors = listOf(Door("t", now - hour)), done = mapOf("t" to now - 30 * 60_000), garden = 4)
        val again = busy.copy(waiting = listOf(waiting("t", "Thandiwe Banda", since = now - 60_000)))
        val (_, town) = plan(again, memory)
        assertThat(town.people.single { it.id == "t" }.state).isEqualTo(TownState.WAITING)
        assertThat(town.garden).isEqualTo(4)
    }

    @Test fun aNewDayKeepsTheGardenAndForgetsTheRest() {
        val memory = TownDay(date = "2026-11-23", doors = listOf(Door("n", now - day)), done = mapOf("n" to now - day), skipped = setOf("t"), garden = 9)
        val (next, town) = plan(busy, memory)
        assertThat(town.garden).isEqualTo(9)
        assertThat(town.done).isEmpty()
        assertThat(next.skipped).isEmpty()
        assertThat(town.doors).contains("t")
    }

    @Test fun notTodayTakesTheDoorOffTheList() {
        val (first, _) = plan(busy)
        val skipped = first.copy(skipped = setOf("t"), doors = first.doors.filterNot { it.id == "t" })
        val (_, town) = plan(busy, skipped)
        assertThat(town.doors).doesNotContain("t")
        assertThat(town.doors).containsAtLeast("c", "m", "b")
    }

    @Test fun oldSilencesAndGroupsAreNotAtTheDoor() {
        val i = input(
            waiting = listOf(waiting("o", "Old Chat", since = now - 30 * day)),
            chats = listOf(chat("o", "Old Chat"), chat("g", "Football group", group = true)),
        )
        val (_, town) = plan(i)
        assertThat(town.doors).isEmpty()
        assertThat(town.people.map { it.id }).doesNotContain("g")
    }

    @Test fun aTownHasSevenHousesAtMost() {
        val many = (1..20).map { person("p$it", "Person $it", tier = 3) }
        assertThat(plan(input(relationships = many)).second.people).hasSize(TownDirector.HOUSES)
    }

    @Test fun phoneNumbersAreNotShortened() {
        assertThat(TownDirector.shortName("+260 97 000 0000")).isEqualTo("+260 97 000 0000")
        assertThat(TownDirector.shortName("Kalulu Irrigation")).isEqualTo("Kalulu")
    }

    @Test fun memorySurvivesARestart() {
        val memory = TownDay("2026-11-24", listOf(Door("t", 5)), mapOf("m" to 7L), setOf("b"), 12)
        assertThat(PrefsTownMemory.decode(PrefsTownMemory.encode(memory))).isEqualTo(memory)
        assertThat(PrefsTownMemory.decode("not json")).isEqualTo(TownDay())
    }
}
