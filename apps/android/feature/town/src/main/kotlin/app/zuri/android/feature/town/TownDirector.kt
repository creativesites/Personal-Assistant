package app.zuri.android.feature.town

import app.zuri.android.domain.inbox.ConversationSummary
import app.zuri.android.domain.inbox.Mood
import app.zuri.android.domain.inbox.PlaceholderKind
import app.zuri.android.domain.inbox.WaitingChat
import app.zuri.android.domain.people.Mission
import app.zuri.android.domain.people.MissionKind
import app.zuri.android.domain.people.Relationship
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** A house's mood, as the game understands it. */
enum class TownState(val wire: String) { WAITING("waiting"), PROMISE("promise"), QUIET("quiet"), DONE("done"), FINE("fine") }

data class TownPerson(
    val id: String,
    val name: String,
    /** What Pip calls them. */
    val short: String,
    val state: TownState,
    val floors: Int,
    val bond: String,
    val note: String,
    val last: String,
    val why: String,
    val line: String,
)

/** One of today's doors, and when it became one (a reply after this moment counts, wherever it was sent from). */
data class Door(val id: String, val since: Long)

/** What the town remembers between visits. Ids and times only, never message text. */
data class TownDay(
    val date: String = "",
    val doors: List<Door> = emptyList(),
    /** Answered today: id to when. */
    val done: Map<String, Long> = emptyMap(),
    /** "Not today". */
    val skipped: Set<String> = emptySet(),
    /** Flowers in the owner's garden. Only ever grows. */
    val garden: Int = 0,
)

data class TownInput(
    val waiting: List<WaitingChat>,
    val relationships: List<Relationship>,
    val missions: List<Mission>,
    val chats: List<ConversationSummary>,
    val context: String,
)

data class TownSnapshot(
    val hour: Int,
    val title: String,
    val subtitle: String,
    val garden: Int,
    val doors: List<String>,
    val done: List<String>,
    val people: List<TownPerson>,
) {
    fun toJson(): String = buildJsonObject {
        put("hour", hour)
        put("title", title)
        put("subtitle", subtitle)
        put("garden", garden)
        putJsonArray("doors") { doors.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        putJsonArray("done") { done.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        putJsonArray("people") {
            people.forEach { p ->
                addJsonObject {
                    put("id", p.id); put("name", p.name); put("short", p.short); put("state", p.state.wire)
                    put("floors", p.floors); put("bond", p.bond); put("note", p.note); put("last", p.last)
                    put("why", p.why); put("line", p.line)
                }
            }
        }
    }.toString()
}

/**
 * Decides who lives in the town today. Pure and repeatable: the same input and memory give the same
 * town. Nothing here punishes: a missed day changes no number, and the garden never shrinks.
 */
object TownDirector {
    const val HOUSES = 7
    const val DOORS = 3
    private const val DAY = 24L * 60 * 60 * 1000
    /** After this long, "they wrote last" is history, not someone standing at the door. */
    private const val WAITING_LASTS = 14 * DAY

    fun plan(input: TownInput, memory: TownDay, now: Long, zone: ZoneId): Pair<TownDay, TownSnapshot> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        var day = if (memory.date == today) memory else TownDay(date = today, garden = memory.garden)

        val chats = input.chats.filterNot { it.isGroup }.associateBy { it.id.value }
        val relationships = input.relationships.associateBy { it.conversationId.value }
        val missions = input.missions.groupBy { it.conversationId.value }
        fun tier(id: String) = relationships[id]?.tier ?: 3

        fun answeredSince(id: String, since: Long): Boolean {
            val at = day.done[id] ?: return false
            return since <= at
        }
        val waiting = input.waiting
            .filter { now - it.waitingSinceMillis <= WAITING_LASTS && !answeredSince(it.id.value, it.waitingSinceMillis) }
            .associateBy { it.id.value }
        val promised = input.missions.filter { it.kind == MissionKind.PROMISE_OVERDUE && it.conversationId.value !in day.done }
            .map { it.conversationId.value }.toSet()
        val quiet = (
            input.missions.filter { it.kind == MissionKind.RECONNECT }.map { it.conversationId.value } +
                input.relationships.filter { r -> r.nextCheckAt?.let { it <= now } == true }.map { it.conversationId.value }
            ).filter { it !in waiting && it !in promised && it !in day.done }.toSet()

        // Today's doors: keep the ones already chosen, credit replies sent from anywhere, then top up.
        var garden = day.garden
        val done = day.done.toMutableMap()
        val kept = day.doors.filter { door ->
            if (door.id in day.skipped) return@filter false
            if (door.id in done) return@filter true
            val chat = chats[door.id]
            if (chat != null && chat.lastFromMe && chat.lastMessageAtMillis > door.since) {
                done[door.id] = chat.lastMessageAtMillis
                garden++
                true
            } else {
                door.id in waiting || door.id in promised || door.id in quiet
            }
        }
        val asking = waiting.values.filter { it.questions > 0 }.sortedWith(compareBy({ tier(it.id.value) }, { it.waitingSinceMillis }))
        val others = waiting.values.filter { it.questions == 0 }.sortedWith(compareBy({ tier(it.id.value) }, { it.waitingSinceMillis }))
        val quietOrdered = quiet.sortedWith(compareBy({ tier(it) }, { relationships[it]?.score ?: 100 }, { it }))
        val wanted = (asking.map { it.id.value } + promised.sortedBy { tier(it) } + others.map { it.id.value } + quietOrdered).distinct()
        val doors = (kept + wanted.filter { id -> id !in day.skipped && id !in done && kept.none { it.id == id } }.map { Door(it, now) })
            .take(maxOf(DOORS, kept.size))
        day = day.copy(doors = doors, done = done, garden = garden)

        // Who gets a house: today's doors first (they live nearest yours), then whoever needs you, then your closest.
        val rest = input.relationships.sortedWith(compareBy({ it.tier }, { -it.score }, { it.name })).map { it.conversationId.value }
        val ids = (doors.map { it.id } + wanted + rest).distinct()
            .filter { it in relationships || it in waiting || it in chats }
            .take(HOUSES)

        val people = ids.map { id ->
            val r = relationships[id]
            val chat = chats[id]
            val w = waiting[id]
            val name = w?.title ?: chat?.title ?: r?.name ?: "Someone"
            val short = shortName(name)
            val state = when {
                w != null -> TownState.WAITING
                id in done -> TownState.DONE
                id in promised -> TownState.PROMISE
                id in quiet -> TownState.QUIET
                else -> TownState.FINE
            }
            val tier = r?.tier ?: 3
            val lastAt = r?.lastInteractionAt ?: chat?.lastMessageAtMillis
            val promise = missions[id]?.firstOrNull { it.kind == MissionKind.PROMISE_OVERDUE }
            TownPerson(
                id = id,
                name = name,
                short = short,
                state = state,
                floors = when { tier <= 1 -> 3; tier <= 3 -> 2; else -> 1 },
                bond = when (tier) { 1 -> "Closest circle"; 2 -> "Close"; 3 -> "Regular"; else -> "Wider circle" },
                note = when (state) {
                    TownState.WAITING -> waitingNote(w!!.waitingSinceMillis, now, zone)
                    TownState.PROMISE -> "a promise is due"
                    TownState.QUIET -> lastAt?.let { "quiet for " + days(daysBetween(it, now, zone)) } ?: "quiet lately"
                    TownState.DONE -> "replied today"
                    TownState.FINE -> lastAt?.let { "spoke " + ago(daysBetween(it, now, zone)) } ?: "settled in"
                },
                last = lastLine(chat, w),
                why = when (state) {
                    TownState.WAITING -> waitingWhy(w!!)
                    TownState.PROMISE -> promise?.body.orEmpty()
                    TownState.QUIET -> r?.reason ?: missions[id]?.firstOrNull()?.body.orEmpty()
                    TownState.DONE -> "You've answered. Nicely done."
                    TownState.FINE -> r?.reason.orEmpty()
                },
                line = line(state, short, w),
            )
        }
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        val part = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; else -> "evening" }
        return day to TownSnapshot(
            hour = hour,
            title = "Good $part",
            subtitle = input.context.ifBlank { "Zuri Town" },
            garden = day.garden,
            doors = day.doors.map { it.id }.filter { id -> people.any { it.id == id } },
            done = day.done.keys.toList(),
            people = people,
        )
    }

    /** The first name, or the whole thing for a phone number. */
    fun shortName(name: String): String {
        val first = name.trim().substringBefore(' ')
        return if (first.isEmpty() || first.first().let { it == '+' || it.isDigit() }) name.trim() else first
    }

    private fun daysBetween(then: Long, now: Long, zone: ZoneId): Long = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(then).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate(),
    ).coerceAtLeast(0)

    private fun days(n: Long) = if (n == 1L) "1 day" else "$n days"
    private fun ago(n: Long) = when (n) { 0L -> "today"; 1L -> "yesterday"; else -> "${days(n)} ago" }

    private fun waitingNote(since: Long, now: Long, zone: ZoneId): String {
        val at = Instant.ofEpochMilli(since).atZone(zone)
        return when (val n = daysBetween(since, now, zone)) {
            0L -> "waiting since %02d:%02d".format(at.hour, at.minute)
            1L -> "waiting since yesterday"
            else -> "waiting ${days(n)}"
        }
    }

    private fun lastLine(chat: ConversationSummary?, waiting: WaitingChat?): String {
        val text = waiting?.lastText ?: chat?.lastText
        val body = text?.trim()?.takeIf { it.isNotEmpty() } ?: placeholder(waiting?.lastPlaceholder ?: chat?.lastPlaceholder)
        if (body.isEmpty()) return ""
        val clipped = if (body.length > 180) body.take(177).trimEnd() + "…" else body
        return if (waiting == null && chat?.lastFromMe == true) "You: $clipped" else clipped
    }

    private fun placeholder(kind: PlaceholderKind?) = when (kind) {
        null -> ""
        PlaceholderKind.PHOTO -> "Sent a photo"
        PlaceholderKind.VIDEO -> "Sent a video"
        PlaceholderKind.VOICE_NOTE, PlaceholderKind.AUDIO -> "Sent a voice note"
        PlaceholderKind.DOCUMENT -> "Sent a document"
        PlaceholderKind.STICKER, PlaceholderKind.GIF -> "Sent a sticker"
        PlaceholderKind.LOCATION -> "Shared a location"
        PlaceholderKind.MISSED_CALL -> "Missed call"
        else -> "Sent a message"
    }

    private fun waitingWhy(w: WaitingChat) = when {
        w.mood == Mood.TENSE -> "This one sounds tense. A calm reply beats a quick one."
        w.questions == 1 -> "They asked you a question."
        w.questions > 1 -> "They asked you ${w.questions} questions."
        w.mood == Mood.LOW -> "They sound a bit low."
        else -> "They wrote last."
    }

    private fun line(state: TownState, name: String, w: WaitingChat?) = when (state) {
        TownState.WAITING -> when {
            w?.mood == Mood.TENSE -> "$name might be upset. No rush; take a breath, then say something kind."
            w?.mood == Mood.LOW -> "$name sounds a bit flat. A warm line from you could lift their day."
            (w?.questions ?: 0) > 0 -> "$name asked you something. Even a short answer helps them plan."
            else -> "$name is at the door. A few words would do."
        }
        TownState.PROMISE -> "You told $name you'd do something. Keeping it today will feel great."
        TownState.QUIET -> "It's been a while with $name. No guilt, just say hello when you like."
        TownState.DONE -> "$name is looked after."
        TownState.FINE -> "$name is doing fine."
    }
}
