package app.zuri.android.domain.memory

import app.zuri.android.domain.business.Loaded

/**
 * The memory hub (docs/MEMORY_API.md): everything Zuri remembers, from the owner's account, to
 * confirm, correct and act on. What the phone extracts leaves it only while [MemoryHub.cloudSync]
 * is on (owner decision 2026-11-29).
 */
data class HubMemory(
    val source: String, val id: String, val kind: String, val text: String,
    val contactId: String?, val contactName: String?, val confidence: Double?, val createdAt: String?,
    val status: String?, val pinned: Boolean, val dueAt: String?, val review: String?,
    /** The server's chat and message ids, for "Open chat at the message"; null when unknown. */
    val conversationId: String?, val messageId: String?,
    val followup: List<String> = emptyList(), val eventId: String? = null, val deviceCalendarRef: String? = null,
) {
    val suggested: Boolean get() = review == "suggested"
    val open: Boolean get() = status == null || status == "open"
    /** A promise or request still owed: these glow in the person view. */
    val owed: Boolean get() = open && kind in setOf("my_promise", "their_promise", "request_to_me")
}

data class Upcoming(val title: String, val at: String?)
data class PersonMemories(val memories: List<HubMemory>, val upcoming: List<Upcoming>)
data class KindAccuracy(val kind: String, val confirmed: Int, val rejected: Int, val edited: Int, val rate: Double?)
data class NeedsPerson(val itemId: String, val personName: String, val candidates: List<Pair<String, String>>)
data class Taught(val items: List<HubMemory>, val needsPerson: List<NeedsPerson>)

enum class RejectReason(val wire: String, val label: String) {
    WRONG_PERSON("wrong_person", "Wrong person"), NOT_A_PROMISE("not_a_promise", "Not a promise"), JOKE("joke", "Just a joke"),
    ALREADY_DONE("already_done", "Already done"), WRONG_DATE("wrong_date", "Wrong date"), WRONG_KIND("wrong_kind", "Wrong kind"), OTHER("other", "Other"),
}

enum class MemoryAction(val wire: String) { TASK("task"), CALENDAR("calendar"), FOLLOWUP("followup"), PIN("pin") }

interface MemoryHub {
    /** Whether the phone's own memories go to the account; null when not connected. */
    suspend fun cloudSync(): Boolean?
    suspend fun setCloudSync(on: Boolean, purge: Boolean): Boolean
    suspend fun feed(source: String? = null): Loaded<List<HubMemory>>
    suspend fun person(contactId: String): Loaded<PersonMemories>
    /** Per-kind accuracy over 30 days (needs cloud sync on). */
    suspend fun accuracy(): List<KindAccuracy>
    suspend fun confirm(m: HubMemory): Boolean
    suspend fun reject(m: HubMemory, reason: RejectReason): Boolean
    suspend fun done(m: HubMemory): Boolean
    suspend fun forget(m: HubMemory): Boolean
    /** Runs an action; returns the (possibly new, derived) item with its event, draft or pin. */
    suspend fun act(m: HubMemory, action: MemoryAction, dueAtIso: String? = null, remindAtIso: String? = null, hasTime: Boolean = true): Result<HubMemory>
    /** Saves the phone calendar's event id on the item, so moves sync both ways. */
    suspend fun linkDeviceEvent(itemId: String, ref: String): Boolean
    suspend fun teach(text: String): Result<Taught>
    suspend fun setPerson(itemId: String, contactId: String): Boolean
    /** The phone's chat for a server conversation id, if it's on the phone. */
    suspend fun localChat(serverConversationId: String): String?
    /** Uploads the phone's memories changed since last time (only while cloud sync is on). */
    suspend fun upload(): Int
    /** A local notification at [atMillis] for a task. */
    fun remind(itemId: String, text: String, atMillis: Long)
}
