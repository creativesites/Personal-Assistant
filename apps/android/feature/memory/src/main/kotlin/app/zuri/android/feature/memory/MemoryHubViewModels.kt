package app.zuri.android.feature.memory

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.cloud.CloudAdvisor
import app.zuri.android.domain.cloud.CloudReplies
import app.zuri.android.domain.memory.HubMemory
import app.zuri.android.domain.memory.KindAccuracy
import app.zuri.android.domain.memory.MemoryAction
import app.zuri.android.domain.memory.MemoryHub
import app.zuri.android.domain.memory.PersonMemories
import app.zuri.android.domain.memory.RejectReason
import app.zuri.android.domain.memory.Taught
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed interface HubUi<out T> {
    data object Loading : HubUi<Nothing>
    data class Ready<T>(val value: T) : HubUi<T>
    data object NotConnected : HubUi<Nothing>
    data class Failed(val message: String) : HubUi<Nothing>
}

private fun <T> Loaded<T>.ui(): HubUi<T> = when (this) { is Loaded.Ok -> HubUi.Ready(value); Loaded.NotConnected -> HubUi.NotConnected; is Loaded.Failed -> HubUi.Failed(message) }

/** Things that can happen to a memory from its action sheet; shown as one line to the owner. */
sealed interface ActionNote { data class Ok(val text: String) : ActionNote; data class Err(val text: String) : ActionNote }

/** Shared by the hub and the person view: what you can do with any one memory. */
abstract class MemoryActionsVm(protected val hub: MemoryHub, private val replies: CloudReplies, private val advisor: CloudAdvisor) : ViewModel() {
    val note = MutableStateFlow<ActionNote?>(null)
    val answer = MutableStateFlow<String?>(null)
    val followup = MutableStateFlow<Pair<HubMemory, List<String>>?>(null)
    abstract fun reload()

    fun task(m: HubMemory, dueAt: java.time.ZonedDateTime) = viewModelScope.launch {
        val iso = dueAt.toOffsetDateTime().toString()
        hub.act(m, MemoryAction.TASK, iso, iso).onSuccess { item ->
            hub.remind(item.id, item.text, dueAt.toInstant().toEpochMilli())
            note.value = ActionNote.Ok("Task set; Zuri will remind you " + dueAt.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")))
        }.onFailure { note.value = ActionNote.Err(it.message ?: "") }
        reload()
    }

    /** Creates the Zuri event; [onPhone] then writes the same event to the phone calendar and links it. */
    fun calendar(m: HubMemory, at: java.time.ZonedDateTime, onPhone: suspend (HubMemory) -> String?) = viewModelScope.launch {
        hub.act(m, MemoryAction.CALENDAR, at.toOffsetDateTime().toString(), null).onSuccess { item ->
            val ref = onPhone(item)
            if (ref != null) hub.linkDeviceEvent(item.id, ref)
            note.value = ActionNote.Ok(if (ref != null) "Added to your phone calendar and Zuri's" else "Added to Zuri's calendar")
        }.onFailure { note.value = ActionNote.Err(it.message ?: "") }
        reload()
    }

    fun followUp(m: HubMemory) = viewModelScope.launch {
        note.value = ActionNote.Ok("Zuri is writing the follow-up…")
        hub.act(m, MemoryAction.FOLLOWUP).onSuccess { item ->
            if (item.followup.isEmpty()) note.value = ActionNote.Err("Zuri couldn't write one for this") else { note.value = null; followup.value = m to item.followup }
        }.onFailure { note.value = ActionNote.Err(it.message ?: "") }
    }

    /** Sends the follow-up from the owner's WhatsApp, through the chat it came from. */
    fun sendFollowUp(m: HubMemory, messages: List<String>) = viewModelScope.launch {
        val local = m.conversationId?.let { hub.localChat(it) }
        val ok = local != null && replies.send(local, messages)
        followup.value = null
        note.value = if (ok) ActionNote.Ok("Sent") else ActionNote.Err("Couldn't send: the chat isn't on this phone")
    }

    fun pin(m: HubMemory) = viewModelScope.launch {
        hub.act(m, MemoryAction.PIN).onSuccess { note.value = ActionNote.Ok("Pinned. Zuri will use it when drafting replies to ${m.contactName ?: "them"}") }
            .onFailure { note.value = ActionNote.Err(it.message ?: "") }
        reload()
    }

    fun forget(m: HubMemory) = viewModelScope.launch { if (hub.forget(m)) note.value = ActionNote.Ok("Forgotten"); reload() }
    fun done(m: HubMemory) = viewModelScope.launch { hub.done(m); reload() }

    fun ask(m: HubMemory) = viewModelScope.launch {
        answer.value = "…"
        answer.value = advisor.ask("Tell me what I should know or do about this, briefly: \"${m.text}\"" + (m.contactName?.let { " (about $it)" } ?: ""), business = false)
            ?: "Couldn't reach Zuri cloud"
    }

    suspend fun chatFor(m: HubMemory): String? = m.conversationId?.let { hub.localChat(it) }
}

data class HubState(val feed: List<HubMemory>, val accuracy: List<KindAccuracy>, val cloudSync: Boolean?)

@HiltViewModel
class MemoryHubViewModel @Inject constructor(
    hub: MemoryHub, replies: CloudReplies, advisor: CloudAdvisor, @ApplicationContext private val context: Context,
) : MemoryActionsVm(hub, replies, advisor) {
    val ui = MutableStateFlow<HubUi<HubState>>(HubUi.Loading)
    val deck = MutableStateFlow<List<HubMemory>>(emptyList())
    val streak = MutableStateFlow(0)
    val teaching = MutableStateFlow<Result<Taught>?>(null)
    val teachBusy = MutableStateFlow(false)
    private val store = context.getSharedPreferences("memory_hub", Context.MODE_PRIVATE)

    init { streak.value = currentStreak() }

    override fun reload() { viewModelScope.launch {
        val feed = hub.feed()
        val sync = hub.cloudSync()
        ui.value = when (feed) {
            is Loaded.Ok -> HubUi.Ready(HubState(feed.value, if (sync == true) hub.accuracy() else emptyList(), sync))
            else -> feed.ui().let { @Suppress("UNCHECKED_CAST") (it as HubUi<HubState>) }
        }
        // Today's deck: up to 10 suggestions, newest first, not already swiped today.
        val seen = store.getStringSet("seen_" + LocalDate.now(), emptySet()).orEmpty()
        deck.value = (feed as? Loaded.Ok)?.value.orEmpty().filter { it.suggested && it.id !in seen }.take(10)
    } }

    private fun swiped(m: HubMemory) {
        val key = "seen_" + LocalDate.now()
        store.edit().putStringSet(key, store.getStringSet(key, emptySet()).orEmpty() + m.id).apply()
        deck.value = deck.value.filterNot { it.id == m.id }
        bumpStreak()
    }

    fun confirm(m: HubMemory) = viewModelScope.launch { swiped(m); hub.confirm(m) }
    fun reject(m: HubMemory, reason: RejectReason) = viewModelScope.launch { swiped(m); hub.reject(m, reason) }
    fun swipeTask(m: HubMemory) { swiped(m); task(m, java.time.ZonedDateTime.now().plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)) }

    fun teach(text: String) = viewModelScope.launch {
        if (text.isBlank()) return@launch
        teachBusy.value = true
        teaching.value = hub.teach(text)
        teachBusy.value = false
        reload()
    }
    fun setPerson(itemId: String, contactId: String) = viewModelScope.launch { hub.setPerson(itemId, contactId); reload() }
    fun clearTeach() { teaching.value = null }

    fun setCloudSync(on: Boolean, purge: Boolean) = viewModelScope.launch { hub.setCloudSync(on, purge); if (on) hub.upload(); reload() }

    /** Days in a row with at least one memory reviewed. */
    private fun currentStreak(): Int {
        val last = store.getString("streak_day", null)?.let { LocalDate.parse(it) } ?: return 0
        return if (last >= LocalDate.now().minusDays(1)) store.getInt("streak", 0) else 0
    }

    private fun bumpStreak() {
        val today = LocalDate.now()
        val last = store.getString("streak_day", null)?.let { LocalDate.parse(it) }
        if (last == today) return
        val n = if (last == today.minusDays(1)) store.getInt("streak", 0) + 1 else 1
        store.edit().putString("streak_day", today.toString()).putInt("streak", n).apply()
        streak.value = n
    }
}

@HiltViewModel
class PersonMemoryViewModel @Inject constructor(saved: SavedStateHandle, hub: MemoryHub, replies: CloudReplies, advisor: CloudAdvisor) : MemoryActionsVm(hub, replies, advisor) {
    val contactId: String = checkNotNull(saved.get<String>("id"))
    val name: String? = saved.get<String>("name")
    val ui = MutableStateFlow<HubUi<PersonMemories>>(HubUi.Loading)
    override fun reload() { viewModelScope.launch { ui.value = hub.person(contactId).ui() } }
}
