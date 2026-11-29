package app.zuri.android.feature.studio

import app.zuri.android.domain.business.BusinessAi
import app.zuri.android.domain.business.ContactDetail
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.Likelihood
import app.zuri.android.domain.business.NextMove
import app.zuri.android.domain.cloud.CloudDraft
import app.zuri.android.domain.cloud.CloudReplies
import app.zuri.android.domain.cloud.DraftOutcome
import app.zuri.android.domain.cloud.ReplyOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface MoveUi {
    data object Idle : MoveUi
    data object Thinking : MoveUi
    data class Ready(val move: NextMove) : MoveUi
    data class Failed(val message: String) : MoveUi
}

sealed interface FollowUi {
    data object Idle : FollowUi
    data object Drafting : FollowUi
    data class Options(val draftId: String, val options: List<ReplyOption>) : FollowUi
    data object Sent : FollowUi
    data class Failed(val message: String) : FollowUi
}

/**
 * The sales coach for one person (shared by the person and deal screens): purchase likelihood, the
 * next best move, and follow-up drafts in the owner's voice that go out only when the owner taps Send.
 */
class Coach(private val scope: CoroutineScope, private val ai: BusinessAi, private val replies: CloudReplies) {
    val likelihood = MutableStateFlow<Likelihood?>(null)
    val move = MutableStateFlow<MoveUi>(MoveUi.Idle)
    val follow = MutableStateFlow<FollowUi>(FollowUi.Idle)
    private var person: ContactDetail? = null
    private var deals: List<Deal> = emptyList()

    fun bind(c: ContactDetail, d: List<Deal>) {
        val first = person?.id != c.id
        person = c; deals = d
        if (first) {
            scope.launch { likelihood.value = ai.likelihood(c.id) }
            nextMove(fresh = false)
        }
    }

    fun nextMove(fresh: Boolean = true) {
        val c = person ?: return
        move.value = MoveUi.Thinking
        scope.launch { move.value = ai.nextMove(c, deals, fresh).fold({ MoveUi.Ready(it) }, { MoveUi.Failed(it.message ?: "") }) }
    }

    /** Drafts from the real chat with this person; [instruction] steers it (nudge to close, share pricing…). */
    fun draft(instruction: String) {
        val conv = person?.conversationId ?: return
        follow.value = FollowUi.Drafting
        scope.launch {
            follow.value = when (val d = replies.draft(conv, null, instruction)) {
                is CloudDraft.Ready -> FollowUi.Options(d.draftId, d.options)
                is CloudDraft.NothingToAnswer -> FollowUi.Failed(d.info ?: "Zuri found nothing to write")
                CloudDraft.AiOff -> FollowUi.Failed("AI is switched off for this chat")
                CloudDraft.Unavailable -> FollowUi.Failed("This chat isn't synced with Zuri cloud")
                is CloudDraft.Failed -> FollowUi.Failed(d.message)
            }
        }
    }

    fun send(draftId: String, option: ReplyOption) {
        val conv = person?.conversationId ?: return
        scope.launch {
            val ok = replies.send(conv, option.messages)
            if (ok) replies.outcome(draftId, option.id, DraftOutcome.SENT, option.messages)
            follow.value = if (ok) FollowUi.Sent else FollowUi.Failed("Couldn't send. Check the connection and try again")
        }
    }

    fun closeFollow() { follow.value = FollowUi.Idle }
}
