package app.zuri.android.feature.documents

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.documents.BrandProfile
import app.zuri.android.domain.documents.DocDraft
import app.zuri.android.domain.documents.DocEvent
import app.zuri.android.domain.documents.DocResult
import app.zuri.android.domain.documents.DocStatus
import app.zuri.android.domain.documents.DocTemplate
import app.zuri.android.domain.documents.DocType
import app.zuri.android.domain.documents.Document
import app.zuri.android.domain.documents.Documents
import app.zuri.android.domain.documents.LineItem
import app.zuri.android.domain.documents.ManualContact
import app.zuri.android.domain.documents.QualityReport
import app.zuri.android.domain.documents.Section
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface DocsUi<out T> {
    data object Loading : DocsUi<Nothing>
    data class Ready<T>(val value: T) : DocsUi<T>
    data object NotConnected : DocsUi<Nothing>
    data class Failed(val message: String) : DocsUi<Nothing>
}

private fun <T> Loaded<T>.ui(): DocsUi<T> = when (this) {
    is Loaded.Ok -> DocsUi.Ready(value)
    Loaded.NotConnected -> DocsUi.NotConnected
    is Loaded.Failed -> DocsUi.Failed(message)
}

/** People a document can be for: customers and leads, without repeats. */
internal suspend fun BusinessStudio.people(): List<Pair<String, String>> {
    val a = (customers() as? Loaded.Ok)?.value.orEmpty().map { it.id to it.name }
    val b = (leads() as? Loaded.Ok)?.value.orEmpty().map { it.id to it.name }
    return (a + b).distinctBy { it.first }.sortedBy { it.second.lowercase() }
}

@HiltViewModel
class DocumentsHomeViewModel @Inject constructor(private val docs: Documents, private val studio: BusinessStudio) : ViewModel() {
    private val _ui = MutableStateFlow<DocsUi<List<Document>>>(DocsUi.Loading)
    val ui: StateFlow<DocsUi<List<Document>>> = _ui
    val people = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val busy = MutableStateFlow(false)

    fun load() = viewModelScope.launch { _ui.value = docs.list().ui() }
    fun loadPeople() = viewModelScope.launch { if (people.value.isEmpty()) people.value = studio.people() }

    /** Zuri drafts it; [done] gets the new document's id, or the reason it couldn't. */
    fun draft(type: DocType, contactId: String, instruction: String, done: (Result<String>) -> Unit) = viewModelScope.launch {
        busy.value = true
        val r = docs.draftWithAi(type, contactId, instruction)
        busy.value = false
        done(when (r) { is DocResult.Ok -> Result.success(r.document.id); is DocResult.Failed -> Result.failure(IllegalStateException(r.message)) })
        if (r is DocResult.Ok) load()
    }
}

data class DocView(val doc: Document, val events: List<DocEvent>, val versions: List<Document>, val chat: List<Pair<String, String>>)

@HiltViewModel
class DocumentViewModel @Inject constructor(
    saved: SavedStateHandle, private val docs: Documents, private val studio: BusinessStudio, private val wa: app.zuri.android.domain.cloud.WhatsAppContacts,
) : ViewModel() {
    val waResults = MutableStateFlow<List<app.zuri.android.domain.cloud.WhatsAppContact>>(emptyList())
    fun searchWa(q: String) = viewModelScope.launch { waResults.value = wa.search(q) }
    private val id: String = checkNotNull(saved.get<String>("id"))
    /** Opened straight after "Save & send": show the send step at once. */
    val sendOnOpen: Boolean = saved.get<Boolean>("send") ?: false
    private val _ui = MutableStateFlow<DocsUi<DocView>>(DocsUi.Loading)
    val ui: StateFlow<DocsUi<DocView>> = _ui
    val busy = MutableStateFlow<String?>(null)
    val note = MutableStateFlow<String?>(null)
    val quality = MutableStateFlow<QualityReport?>(null)
    /** Set when an action produced another document (a conversion, revision or copy) to open. */
    val opened = MutableStateFlow<String?>(null)
    val gone = MutableStateFlow(false)

    fun load() = viewModelScope.launch {
        _ui.value = when (val r = docs.get(id)) {
            is Loaded.Ok -> DocsUi.Ready(DocView(r.value.first, r.value.second, docs.versions(id), docs.chatHistory(id)))
            Loaded.NotConnected -> DocsUi.NotConnected
            is Loaded.Failed -> DocsUi.Failed(r.message)
        }
    }

    private fun run(label: String, block: suspend () -> String?) = viewModelScope.launch {
        busy.value = label
        note.value = block()
        busy.value = null
        load()
    }

    private fun DocResult.msg(openOther: Boolean = false): String? = when (this) {
        is DocResult.Ok -> { if (openOther) opened.value = document.id; null }
        is DocResult.Failed -> message
    }

    fun setStatus(s: DocStatus) = run(s.wire) { docs.setStatus(id, s).msg() }
    fun convert() = run("convert") { docs.convert(id).msg(openOther = true) }
    fun revise() = run("revise") { docs.revise(id).msg(openOther = true) }
    fun duplicate() = run("duplicate") { docs.duplicate(id).msg(openOther = true) }
    fun render() = run("render") { docs.render(id) }
    fun send(caption: String?, toContactId: String? = null) = run("send") { docs.sendOnWhatsApp(id, caption, toContactId) ?: "SENT" }
    val people = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    fun loadPeople() = viewModelScope.launch { if (people.value.isEmpty()) people.value = studio.people() }
    fun delete() = viewModelScope.launch {
        busy.value = "delete"
        val p = docs.delete(id)
        busy.value = null
        if (p == null) gone.value = true else note.value = p
    }
    fun ask(instruction: String) = run("chat") { docs.chat(id, instruction).fold({ null }, { it.message }) }
    fun check() = viewModelScope.launch { busy.value = "quality"; quality.value = docs.quality(id); busy.value = null }
    fun shareLink(token: String) = docs.shareLink(token)
}

@HiltViewModel
class PdfViewModel @Inject constructor(saved: SavedStateHandle, private val docs: Documents) : ViewModel() {
    private val id: String = checkNotNull(saved.get<String>("id"))
    val path = MutableStateFlow<Result<String>?>(null)
    fun load() = viewModelScope.launch { path.value = null; path.value = docs.pdf(id) }
}

/** The editor's working copy; totals are computed live by DocumentMath. */
data class EditorState(
    val loading: Boolean = true,
    val existingId: String? = null,
    val type: DocType = DocType.QUOTATION,
    val title: String = "",
    val currency: String = "ZMW",
    val items: List<LineItem> = emptyList(),
    val sections: List<Section> = emptyList(),
    val notes: String = "",
    val terms: String = "",
    val validUntil: String = "",
    val dueDate: String = "",
    val contactId: String? = null,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val manual: ManualContact? = null,
    val templateId: String? = null,
    val profileId: String? = null,
    val templates: List<DocTemplate> = emptyList(),
    val profiles: List<BrandProfile> = emptyList(),
    val people: List<Pair<String, String>> = emptyList(),
    /** The catalog, for adding a line from a product (price and name filled in). */
    val catalog: List<app.zuri.android.domain.business.Product> = emptyList(),
    val saving: Boolean = false,
    val problem: String? = null,
    /** A different addressee ("Bill to") than the person it's sent to; null = same as the client. */
    val billTo: app.zuri.android.domain.documents.BillTo? = null,
    val dealId: String? = null,
    val addingClient: Boolean = false,
) {
    val defaultTax: Double? get() = profiles.firstOrNull { it.id == profileId }?.taxRate?.takeIf { it > 0 }
}

@HiltViewModel
class EditorViewModel @Inject constructor(
    saved: SavedStateHandle, private val docs: Documents, private val studio: BusinessStudio, private val wa: app.zuri.android.domain.cloud.WhatsAppContacts,
) : ViewModel() {
    val waResults = MutableStateFlow<List<app.zuri.android.domain.cloud.WhatsAppContact>>(emptyList())
    fun searchWa(q: String) = viewModelScope.launch { waResults.value = wa.search(q) }
    /** Sends to this WhatsApp contact (and links the document to them). */
    fun pickWa(c: app.zuri.android.domain.cloud.WhatsAppContact) = update { it.copy(contactId = c.id, contactName = c.name, contactPhone = c.phone, manual = null) }
    private val editId: String? = saved.get<String>("id")
    private val startType: String? = saved.get<String>("type")
    private val startContact: String? = saved.get<String>("contactId")
    private val startContactName: String? = saved.get<String>("contactName")
    private val startDeal: String? = saved.get<String>("dealId")
    val state = MutableStateFlow(EditorState())
    /** The saved document's id, and whether to open the send step straight away. */
    val saved = MutableStateFlow<Pair<String, Boolean>?>(null)

    init {
        viewModelScope.launch {
            val templates = docs.templates()
            val profiles = docs.profiles()
            val default = profiles.firstOrNull { it.isDefault } ?: profiles.firstOrNull()
            var s = EditorState(loading = false, templates = templates, profiles = profiles, profileId = default?.id,
                currency = default?.currency ?: "ZMW", terms = default?.terms.orEmpty(), type = DocType.of(startType ?: "quotation"),
                contactId = startContact, contactName = startContactName, dealId = startDeal)
            if (editId != null) (docs.get(editId) as? Loaded.Ok)?.value?.first?.let { d ->
                s = s.copy(existingId = d.id, type = d.type, title = d.title, currency = d.currency, items = d.items, sections = d.sections,
                    notes = d.notes.orEmpty(), terms = d.terms.orEmpty(), validUntil = d.validUntil.orEmpty(), dueDate = d.dueDate.orEmpty(),
                    contactId = d.contactId, contactName = d.contactName, manual = d.manualContact, templateId = d.templateId,
                    profileId = d.businessProfileId ?: s.profileId, billTo = d.billTo)
            }
            if (s.items.isEmpty() && s.type.priced) s = s.copy(items = listOf(LineItem("", 1.0, 0, taxPct = s.defaultTax)))
            state.value = s
            state.value = state.value.copy(people = studio.people())
            state.value = state.value.copy(catalog = (studio.products() as? Loaded.Ok)?.value.orEmpty().filter { it.status == "active" && it.priceCents != null })
        }
    }

    fun update(change: (EditorState) -> EditorState) { state.value = change(state.value).copy(problem = null) }

    /** Creates a company (brand profile) from the editor, uploads its logo, and picks it. */
    fun addCompany(c: app.zuri.android.domain.documents.CompanyProfile, logo: Pair<ByteArray, String>?, done: (Boolean) -> Unit) = viewModelScope.launch {
        update { it.copy(saving = true) }
        val saved = docs.saveCompany(c).getOrNull()
        if (saved?.id != null && logo != null) docs.uploadLogo(saved.id!!, logo.first, logo.second)
        val profiles = docs.profiles()
        update { it.copy(saving = false, profiles = profiles, profileId = saved?.id ?: it.profileId, problem = if (saved == null) "Couldn't save the company" else null) }
        done(saved != null)
    }

    /** Past addressees first, then matching contacts, for the Bill to picker. */
    val addressees = MutableStateFlow<List<app.zuri.android.domain.documents.BillTo>>(emptyList())
    private var search: kotlinx.coroutines.Job? = null
    fun searchAddressees(q: String) { search?.cancel(); search = viewModelScope.launch { kotlinx.coroutines.delay(250); addressees.value = docs.addressees(q) } }

    /** Adds a new client to the account and picks them. */
    fun addClient(name: String, phone: String?, email: String?, company: String?, done: (Boolean) -> Unit) = viewModelScope.launch {
        update { it.copy(addingClient = true) }
        val id = studio.addClient(name, phone, email, company)
        if (id != null) update { it.copy(contactId = id, contactName = name.trim(), manual = null, people = listOf(id to name.trim()) + it.people, addingClient = false) }
        else update { it.copy(addingClient = false, problem = "Couldn't add the client. Check the connection") }
        done(id != null)
    }

    fun save(andSend: Boolean = false) = viewModelScope.launch {
        val s = state.value
        val items = s.items.filter { it.description.isNotBlank() && it.quantity > 0 }
        if (s.contactId == null && s.manual?.name.isNullOrBlank()) { update { it.copy(problem = "Choose who it's for") }; return@launch }
        if (s.type.priced && items.isEmpty()) { update { it.copy(problem = "Add at least one line with a description") }; return@launch }
        state.value = s.copy(saving = true)
        val d = DocDraft(s.type, s.title.ifBlank { null }, s.currency, items, s.sections, s.notes.ifBlank { null }, s.terms.ifBlank { null },
            s.validUntil.ifBlank { null }, s.dueDate.ifBlank { null }, s.contactId, s.manual.takeIf { s.contactId == null }, s.templateId, s.profileId,
            billTo = s.billTo?.takeIf { it.name.isNotBlank() }, dealId = s.dealId)
        val r = if (s.existingId != null) docs.update(s.existingId, d) else docs.create(d)
        state.value = state.value.copy(saving = false)
        when (r) {
            is DocResult.Ok -> saved.value = r.document.id to andSend
            is DocResult.Failed -> update { it.copy(problem = r.message) }
        }
    }
}
