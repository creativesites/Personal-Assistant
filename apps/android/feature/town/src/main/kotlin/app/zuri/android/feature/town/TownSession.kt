package app.zuri.android.feature.town

import app.zuri.android.core.common.Clock
import app.zuri.android.core.common.ZuriLog
import app.zuri.android.domain.cloud.CloudDraft
import app.zuri.android.domain.cloud.CloudReplies
import app.zuri.android.domain.cloud.DraftOutcome
import app.zuri.android.domain.cloud.ReplyOption
import app.zuri.android.domain.context.ActiveContextProvider
import app.zuri.android.domain.inbox.ConversationId
import app.zuri.android.domain.inbox.ConversationInsights
import app.zuri.android.domain.inbox.DraftAction
import app.zuri.android.domain.inbox.DraftFeedback
import app.zuri.android.domain.inbox.DraftResult
import app.zuri.android.domain.inbox.InboxRepository
import app.zuri.android.domain.inbox.ReplyDrafter
import app.zuri.android.domain.inbox.ReplyResult
import app.zuri.android.domain.inbox.ReplySender
import app.zuri.android.domain.people.Missions
import app.zuri.android.domain.people.Relationships
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

sealed interface TownSend {
    data object Sent : TownSend
    data class NotSent(val message: String) : TownSend
}

/**
 * The town's view of Zuri: a live snapshot, drafts for one neighbour, and sending the one the owner
 * tapped. It reads and writes only through the same domain interfaces the rest of the app uses, and
 * sends the same way the conversation screen does.
 */
class TownSession @Inject constructor(
    private val context: ActiveContextProvider,
    private val insights: ConversationInsights,
    private val relationships: Relationships,
    private val missions: Missions,
    private val inbox: InboxRepository,
    private val replies: ReplySender,
    private val drafter: ReplyDrafter,
    private val cloud: CloudReplies,
    private val feedback: DraftFeedback,
    private val memory: TownMemory,
    private val clock: Clock,
) {
    /** Who is in the latest snapshot; a send for anyone else is refused. */
    @Volatile private var residents: Set<String> = emptySet()
    private val sending: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val cloudDrafts = ConcurrentHashMap<String, Pair<String, List<ReplyOption>>>()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun snapshots(zone: ZoneId = ZoneId.systemDefault()): Flow<String> {
        val input = context.active.flatMapLatest { active ->
            if (active == null) {
                flowOf(TownInput(emptyList(), emptyList(), emptyList(), emptyList(), ""))
            } else {
                val ids = active.ids
                combine(
                    insights.observeWaiting(ids),
                    relationships.observe(ids.toList()),
                    missions.observeOpen(ids.toList()),
                    inbox.observeConversations(ids),
                ) { w, r, m, c -> TownInput(w, r, m, c, active.label) }
            }
        }
        // The clock moves the light and the "waiting since" notes on, even when nothing arrives.
        val minutes = flow { while (true) { emit(clock.nowMillis() / 60_000); delay(60_000) } }
        return combine(input, memory.day, minutes) { i, _, _ -> i }
            .map { i ->
                var snapshot: TownSnapshot? = null
                memory.update { day ->
                    val (next, town) = TownDirector.plan(i, day, clock.nowMillis(), zone)
                    snapshot = town
                    next
                }
                val town = checkNotNull(snapshot)
                residents = town.people.map { it.id }.toSet()
                town.toJson()
            }
            .distinctUntilChanged()
    }

    /** Refreshes scores and nudges, as opening Today does. */
    suspend fun refresh() {
        guard("refresh") { relationships.refresh() }
    }

    /** The cloud reply engine first, then the on-device drafter, then plain friendly openers. */
    suspend fun drafts(id: String): String {
        val conversation = ConversationId(id)
        var note = ""
        var options: List<Pair<String, String>> = emptyList()
        val ready = guard("cloud_draft") {
            cloud.latest(id) ?: cloud.draft(id) as? CloudDraft.Ready
        }
        if (ready != null && ready.options.isNotEmpty()) {
            cloudDrafts[id] = ready.draftId to ready.options
            options = ready.options.take(3).mapIndexed { i, o -> label(o.tone, i) to o.messages.joinToString("\n\n") }
            note = "Drafted by Zuri. Nothing goes out until you tap send."
        } else {
            val local = guard("local_draft") { drafter.draft(conversation) }
            if (local is DraftResult.Drafts && local.drafts.isNotEmpty()) {
                options = local.drafts.take(3).mapIndexed { i, text -> label(null, i) to text }
                note = if (local.byModel) "Written on your phone. Nothing goes out until you tap send." else "Quick replies. Nothing goes out until you tap send."
            }
        }
        if (options.isEmpty()) {
            options = OPENERS
            note = "Simple openers. Pick one, or write your own."
        }
        val sendable = canSend(id)
        if (!sendable) note = "Zuri can't send to this chat from here."
        return buildJsonObject {
            putJsonArray("options") { options.forEach { (label, text) -> addJsonObject { put("label", label); put("text", text) } } }
            put("sendable", sendable)
            put("note", note)
        }.toString()
    }

    private suspend fun canSend(id: String): Boolean =
        guard("can_send") { replies.observeCanReply(ConversationId(id)).first() || cloud.state(id).first().linked } == true

    /** Sends exactly [text], which the owner saw and tapped. Never called for anything else. */
    suspend fun send(id: String, text: String): TownSend {
        if (id !in residents || text.isBlank()) return TownSend.NotSent("Open the chat to reply.")
        if (!sending.add(id)) return TownSend.NotSent("Already sending.")
        var gone = 0
        try {
            val conversation = ConversationId(id)
            // Blank lines separate WhatsApp messages, as in the conversation screen.
            val messages = text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
            val result: ReplyResult = if (replies.observeCanReply(conversation).first()) {
                var r: ReplyResult = ReplyResult.Sent
                for ((i, m) in messages.withIndex()) {
                    r = replies.reply(conversation, m)
                    if (r != ReplyResult.Sent) break
                    gone++
                    if (i < messages.lastIndex) delay(700)
                }
                r
            } else if (cloud.send(id, messages)) {
                ReplyResult.Sent
            } else {
                ReplyResult.Failed("cloud")
            }
            if (result != ReplyResult.Sent) return TownSend.NotSent(if (gone > 0) PARTLY else FAILED)
            remember(id)
            guard("feedback") {
                val (draftId, options) = cloudDrafts.remove(id) ?: (null to emptyList())
                val option = options.firstOrNull { it.messages.joinToString("\n\n") == text }
                if (draftId != null && option != null) cloud.outcome(draftId, option.id, DraftOutcome.SENT, messages)
                else feedback.record(conversation, text, DraftAction.SENT_AS_IS)
            }
            return TownSend.Sent
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ZuriLog.w("Town", "send_failed", "error" to e.javaClass.simpleName)
            return TownSend.NotSent(if (gone > 0) PARTLY else FAILED)
        } finally {
            sending.remove(id)
        }
    }

    private fun remember(id: String) {
        val now = clock.nowMillis()
        memory.update { day ->
            val first = id !in day.done
            day.copy(done = day.done + (id to now), garden = if (first) day.garden + 1 else day.garden)
        }
    }

    /** "Not today": the door leaves today's list, with no penalty. */
    fun later(id: String) {
        memory.update { day -> day.copy(skipped = day.skipped + id, doors = day.doors.filterNot { it.id == id }) }
    }

    private suspend fun <T> guard(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ZuriLog.w("Town", "${what}_failed", "error" to e.javaClass.simpleName)
        null
    }

    private fun label(tone: String?, index: Int): String =
        tone?.trim()?.substringBefore(' ')?.takeIf { it.length in 2..8 }?.replaceFirstChar { it.uppercase() } ?: "${index + 1}"

    internal companion object {
        const val FAILED = "That didn't send. You can reply in the chat instead."
        const val PARTLY = "Only part of that went. Check the chat before sending again."

        val OPENERS = listOf(
            "Hello" to "Hey! You crossed my mind. How have you been?",
            "Warm" to "Hi! Just thinking of you. Hope your week is going well.",
            "Plan" to "It's been a while. Fancy catching up soon?",
        )
    }
}
