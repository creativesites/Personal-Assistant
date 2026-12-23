package app.zuri.android.feature.town

import app.zuri.android.core.common.Clock
import app.zuri.android.domain.cloud.ChatAi
import app.zuri.android.domain.cloud.CloudDraft
import app.zuri.android.domain.cloud.CloudReplies
import app.zuri.android.domain.cloud.DraftOutcome
import app.zuri.android.domain.context.ActiveContext
import app.zuri.android.domain.context.ActiveContextProvider
import app.zuri.android.domain.inbox.ConversationDetail
import app.zuri.android.domain.inbox.ConversationId
import app.zuri.android.domain.inbox.ConversationInsight
import app.zuri.android.domain.inbox.ConversationInsights
import app.zuri.android.domain.inbox.ConversationSummary
import app.zuri.android.domain.inbox.DraftAction
import app.zuri.android.domain.inbox.DraftFeedback
import app.zuri.android.domain.inbox.DraftResult
import app.zuri.android.domain.inbox.InboxRepository
import app.zuri.android.domain.inbox.MessageId
import app.zuri.android.domain.inbox.ReplyDrafter
import app.zuri.android.domain.inbox.ReplyResult
import app.zuri.android.domain.inbox.ReplySender
import app.zuri.android.domain.inbox.SummaryResult
import app.zuri.android.domain.inbox.WaitingChat
import app.zuri.android.domain.capture.SourceKind
import app.zuri.android.domain.people.Mission
import app.zuri.android.domain.people.MissionTally
import app.zuri.android.domain.people.Missions
import app.zuri.android.domain.people.Relationship
import app.zuri.android.domain.people.Relationships
import app.zuri.android.domain.workspace.Workspace
import app.zuri.android.domain.workspace.WorkspaceAccent
import app.zuri.android.domain.workspace.WorkspaceId
import app.zuri.android.domain.workspace.WorkspaceKind
import com.google.common.truth.Truth.assertThat
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Sending: only the tapped text, only to someone in the town, and nothing marked done unless it went. */
class TownSessionTest {
    private val sent = mutableListOf<Pair<String, String>>()
    private var notificationReply = true
    private var cloudSends = false
    private var replyResult: ReplyResult = ReplyResult.Sent
    private var failAfter = Int.MAX_VALUE
    private val memory = InMemoryTownMemory()
    private val feedback = mutableListOf<Pair<String, DraftAction>>()

    private val replies = object : ReplySender {
        override fun observeCanReply(id: ConversationId) = flowOf(notificationReply)
        override suspend fun reply(id: ConversationId, text: String, automatic: Boolean): ReplyResult {
            assertThat(automatic).isFalse()
            val result = if (sent.size >= failAfter) ReplyResult.NotAvailable else replyResult
            if (result == ReplyResult.Sent) sent += id.value to text
            return result
        }
    }
    private val cloud = object : CloudReplies {
        override fun state(conversationId: String) = flowOf(ChatAi(linked = false, aiEnabled = false, partner = false, isGroup = false))
        override suspend fun draft(conversationId: String, answer: Pair<String, String>?, instruction: String?): CloudDraft = CloudDraft.Unavailable
        override suspend fun outcome(draftId: String, optionId: String?, outcome: DraftOutcome, sentMessages: List<String>?) = Unit
        override suspend fun setAiEnabled(conversationId: String, enabled: Boolean) = false
        override suspend fun setPartner(conversationId: String, partner: Boolean) = false
        override suspend fun send(conversationId: String, messages: List<String>): Boolean {
            if (cloudSends) messages.forEach { sent += conversationId to it }
            return cloudSends
        }
    }

    private val session = TownSession(
        context = object : ActiveContextProvider {
            override val active: Flow<ActiveContext?> = flowOf(
                Workspace(WorkspaceId("personal"), WorkspaceKind.PERSONAL, "Personal", WorkspaceAccent.TEAL, 0).let { ActiveContext(it, listOf(it), hybrid = false) },
            )
        },
        insights = object : ConversationInsights {
            override fun observe(id: ConversationId): Flow<ConversationInsight> = flowOf(ConversationInsight())
            override suspend fun summarize(id: ConversationId): SummaryResult = SummaryResult.NoModel
            override fun observeWaiting(workspaces: Set<WorkspaceId>): Flow<List<WaitingChat>> =
                flowOf(listOf(WaitingChat(ConversationId("a"), "Thandiwe", "Are we still on?", null, 500, 1, null)))
        },
        relationships = object : Relationships {
            override fun observe(workspaces: List<WorkspaceId>): Flow<List<Relationship>> = flowOf(emptyList())
            override suspend fun setTier(id: ConversationId, tier: Int) = Unit
            override suspend fun refresh() = Unit
        },
        missions = object : Missions {
            override fun observeOpen(workspaces: List<WorkspaceId>): Flow<List<Mission>> = flowOf(emptyList())
            override fun observeToday(workspaces: List<WorkspaceId>): Flow<MissionTally> = flowOf(MissionTally(0, 0))
            override suspend fun done(id: String) = Unit
            override suspend fun dismiss(id: String) = Unit
        },
        inbox = object : InboxRepository {
            override fun observeConversations(workspaces: Set<WorkspaceId>): Flow<List<ConversationSummary>> = flowOf(emptyList())
            override fun observeConversation(id: ConversationId): Flow<ConversationDetail?> = flowOf(null)
            override suspend fun markRead(id: ConversationId) = Unit
            override suspend fun deleteMessage(id: MessageId) = Unit
            override suspend fun deleteConversation(id: ConversationId) = Unit
            override suspend fun excludeConversation(id: ConversationId) = Unit
            override suspend fun deleteAllFrom(source: SourceKind) = 0
            override suspend fun messageCount(source: SourceKind) = 0
        },
        replies = replies,
        drafter = object : ReplyDrafter {
            override suspend fun draft(id: ConversationId): DraftResult = DraftResult.NoModel
            override suspend fun draftForAuto(id: ConversationId): DraftResult = error("the town never auto-replies")
        },
        cloud = cloud,
        feedback = object : DraftFeedback {
            override suspend fun record(id: ConversationId, draft: String, action: DraftAction, finalText: String?) {
                feedback += draft to action
            }
        },
        memory = memory,
        clock = Clock { 1_000L },
    )

    /** A real snapshot puts "a" (and nobody else) in the town. */
    private suspend fun seat() {
        assertThat(session.snapshots(ZoneOffset.UTC).first()).contains("Thandiwe")
    }

    @Test fun sendsExactlyTheTappedTextAndPlantsOneFlower() = runTest {
        seat()
        assertThat(session.send("a", "Yes, Saturday is on!")).isEqualTo(TownSend.Sent)
        assertThat(sent).containsExactly("a" to "Yes, Saturday is on!")
        assertThat(memory.day.value.garden).isEqualTo(1)
        assertThat(feedback).containsExactly("Yes, Saturday is on!" to DraftAction.SENT_AS_IS)
    }

    @Test fun aFailedSendMarksNothing() = runTest {
        seat()
        replyResult = ReplyResult.NotAvailable
        assertThat(session.send("a", "Hello")).isInstanceOf(TownSend.NotSent::class.java)
        assertThat(memory.day.value.done).isEmpty()
        assertThat(memory.day.value.garden).isEqualTo(0)
    }

    @Test fun withoutAReplyButtonItUsesTheCloudSessionOrSaysSo() = runTest {
        seat()
        notificationReply = false
        assertThat(session.send("a", "Hello")).isInstanceOf(TownSend.NotSent::class.java)
        cloudSends = true
        assertThat(session.send("a", "Hello")).isEqualTo(TownSend.Sent)
        assertThat(sent).containsExactly("a" to "Hello")
    }

    @Test fun aHalfSentReplySaysSo() = runTest {
        seat()
        failAfter = 1
        assertThat(session.send("a", "Yes!\n\nSee you Saturday.")).isEqualTo(TownSend.NotSent(TownSession.PARTLY))
        assertThat(sent).containsExactly("a" to "Yes!")
        assertThat(memory.day.value.done).isEmpty()
    }

    @Test fun refusesSomeoneWhoIsNotInTheTown() = runTest {
        seat()
        assertThat(session.send("stranger", "Hello")).isInstanceOf(TownSend.NotSent::class.java)
        assertThat(sent).isEmpty()
    }

    @Test fun draftsFallBackToOpenersAndSayWhenSendingIsImpossible() = runTest {
        notificationReply = false
        val json = session.drafts("a")
        assertThat(json).contains("\"sendable\":false")
        assertThat(json).contains(TownSession.OPENERS.first().second)
    }
}
