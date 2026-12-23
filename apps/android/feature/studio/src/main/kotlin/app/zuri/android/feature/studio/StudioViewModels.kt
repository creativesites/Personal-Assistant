package app.zuri.android.feature.studio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.zuri.android.domain.business.ActionBundle
import app.zuri.android.domain.business.BusinessPulse
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.Customer
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.NoticedEvent
import app.zuri.android.domain.business.Product
import app.zuri.android.domain.business.ProjectDetail
import app.zuri.android.domain.business.ProjectSummary
import app.zuri.android.domain.business.StockMove
import app.zuri.android.domain.business.Supplier
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

/** A screen's data: loading, then what the cloud returned (or why it couldn't). */
sealed interface Ui<out T> {
    data object Loading : Ui<Nothing>
    /** [cachedAt]: shown from the phone's saved copy because the cloud couldn't be reached. */
    data class Ready<T>(val value: T, val cachedAt: Long? = null) : Ui<T>
    data object NotConnected : Ui<Nothing>
    data class Failed(val message: String) : Ui<Nothing>
}

internal fun <T> Loaded<T>.ui(): Ui<T> = when (this) {
    is Loaded.Ok -> Ui.Ready(value, cachedAt)
    Loaded.NotConnected -> Ui.NotConnected
    is Loaded.Failed -> Ui.Failed(message)
}

/** Loads one thing from the studio and reloads after every change, keeping the old view meanwhile. */
abstract class StudioVm<T> : ViewModel() {
    private val _ui = MutableStateFlow<Ui<T>>(Ui.Loading)
    val ui: StateFlow<Ui<T>> = _ui
    val busy = MutableStateFlow(false)
    protected abstract suspend fun fetch(): Loaded<T>

    fun load() = viewModelScope.launch { _ui.value = fetch().ui() }

    /** Runs a write, then reloads. [done] gets whether the server accepted it. */
    protected fun change(block: suspend () -> Boolean, done: (Boolean) -> Unit = {}) = viewModelScope.launch {
        busy.value = true
        val ok = block()
        _ui.value = fetch().ui().let { if (it is Ui.Failed && _ui.value is Ui.Ready) _ui.value else it }
        busy.value = false
        done(ok)
    }
}

data class Hub(val pulse: BusinessPulse?, val bundles: List<ActionBundle>, val noticed: List<NoticedEvent>, val brief: app.zuri.android.domain.business.BusinessBrief? = null)

@HiltViewModel
class StudioHubViewModel @Inject constructor(private val studio: BusinessStudio, private val ai: app.zuri.android.domain.business.BusinessAi) : StudioVm<Hub>() {
    /** "Ask your business": matching records and Zuri's advice, side by side. */
    val answer = MutableStateFlow<AskUi>(AskUi.Idle)
    fun ask(q: String) {
        if (q.isBlank()) return
        answer.value = AskUi.Working(q)
        viewModelScope.launch {
            val found = async { ai.find(q).getOrNull() }
            val advice = async { ai.advise(q).getOrNull() }
            answer.value = AskUi.Done(q, found.await(), advice.await())
        }
    }
    fun clearAnswer() { answer.value = AskUi.Idle }
    override suspend fun fetch(): Loaded<Hub> {
        val pulse = studio.pulse()
        if (pulse is Loaded.NotConnected) return Loaded.NotConnected
        val bundles = (studio.bundles() as? Loaded.Ok)?.value.orEmpty()
        val noticed = (studio.noticed() as? Loaded.Ok)?.value.orEmpty()
        val p = (pulse as? Loaded.Ok)?.value
        if (p == null && pulse is Loaded.Failed && bundles.isEmpty() && noticed.isEmpty()) return pulse
        val brief = (ai.brief() as? Loaded.Ok)?.value
        return Loaded.Ok(Hub(p, bundles, noticed, brief), (pulse as? Loaded.Ok)?.cachedAt)
    }
    /** Runs the chosen steps; [done] gets a one-line result for the owner. */
    fun approve(bundle: ActionBundle, chosen: Set<Int>, done: (app.zuri.android.domain.business.BundleResult) -> Unit) {
        var result: app.zuri.android.domain.business.BundleResult? = null
        change({ studio.approveBundle(bundle, chosen).also { result = it }.failed == 0 }) { result?.let(done) }
    }
    fun dismissNoticed(id: String) = change({ studio.dismissNoticed(id) })
    fun dismissBundle(id: String) = change({ studio.dismissBundle(id) })
}

@HiltViewModel
class CustomersViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Customer>>() {
    override suspend fun fetch() = studio.customers()
    fun create(name: String, phone: String?, company: String?, done: (Boolean) -> Unit) = change({ studio.createCustomer(name, phone, company) }, done)
}

@HiltViewModel
class LeadsViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<app.zuri.android.domain.business.Lead>>() {
    override suspend fun fetch() = studio.leads()
    fun move(id: String, stage: String?) = change({ studio.setLeadStage(id, stage) })
}

@HiltViewModel
class DealsViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Deal>>() {
    override suspend fun fetch() = studio.deals()
    fun move(deal: Deal, stage: DealStage) = change({ studio.moveDeal(deal.id, stage) })
    fun create(contactId: String, title: String, valueCents: Long?, stage: DealStage, done: (Boolean) -> Unit) = change({ studio.createDeal(contactId, title, valueCents, stage) }, done)

    /** People a new deal can be with: customers and leads, without repeats. */
    val people = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    fun loadPeople() = viewModelScope.launch {
        val a = (studio.customers() as? Loaded.Ok)?.value.orEmpty().map { it.id to it.name }
        val b = (studio.leads() as? Loaded.Ok)?.value.orEmpty().map { it.id to it.name }
        people.value = (a + b).distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
}

@HiltViewModel
class ProjectsViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<ProjectSummary>>() {
    override suspend fun fetch() = studio.projects()
    fun create(title: String, dueDate: String?, done: (Boolean) -> Unit) = change({ studio.createProject(title, null, dueDate) }, done)
}

@HiltViewModel
class ProjectViewModel @Inject constructor(saved: SavedStateHandle, studio: BusinessStudio) : DetailVm<ProjectDetail>(studio, saved) {
    override suspend fun fetch() = studio.project(id)
    fun toggle(taskId: String, done: Boolean) = change({ studio.setTaskDone(id, taskId, done) })
    fun addTask(title: String) { if (title.isNotBlank()) change({ studio.addTask(id, title) }) }
    fun startTimer() = change({ studio.startTimer(id) })
    fun stopTimer(entryId: String) = change({ studio.stopTimer(id, entryId) })
}

@HiltViewModel
class CatalogViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Product>>() {
    override suspend fun fetch() = studio.products()
    fun move(p: Product, move: StockMove, qty: Int, reason: String?, done: (Boolean) -> Unit) = change({ studio.moveStock(p.id, move, qty, reason) }, done)
    fun create(name: String, priceCents: Long?, service: Boolean, stock: Int?, minimum: Int?, done: (Boolean) -> Unit) =
        change({ studio.createProduct(name, priceCents, "ZMW", service, stock, minimum) }, done)
}

@HiltViewModel
class SuppliersViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Supplier>>() {
    override suspend fun fetch() = studio.suppliers()
    fun create(company: String, phone: String?, done: (Boolean) -> Unit) = change({ studio.createSupplier(company, phone) }, done)
}

// ── Detail screens: one item, editable ─────────────────────────────────────

/** Shared by detail screens: the last server complaint, shown until the next action. */
abstract class DetailVm<T>(protected val studio: BusinessStudio, private val saved: SavedStateHandle) : StudioVm<T>() {
    protected val id: String get() = checkNotNull(saved.get<String>("id"))
    val problem = MutableStateFlow<String?>(null)
    val gone = MutableStateFlow(false)

    /** Saves [fields] on [entity]; [done] gets true when the server accepted them. */
    fun edit(entity: app.zuri.android.domain.business.Entity, fields: Map<String, Any?>, done: (Boolean) -> Unit = {}) {
        var p: String? = null
        change({ studio.edit(entity, id, fields).also { p = it } == null }) { ok -> problem.value = p; done(ok) }
    }

    fun delete(entity: app.zuri.android.domain.business.Entity) = viewModelScope.launch {
        busy.value = true
        val p = studio.delete(entity, id)
        busy.value = false
        problem.value = p
        if (p == null) gone.value = true
    }
}

data class ContactView(val contact: app.zuri.android.domain.business.ContactDetail, val deals: List<Deal>, val docs: List<app.zuri.android.domain.documents.Document> = emptyList())

@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    saved: SavedStateHandle, studio: BusinessStudio, ai: app.zuri.android.domain.business.BusinessAi, replies: app.zuri.android.domain.cloud.CloudReplies,
    private val docs: app.zuri.android.domain.documents.Documents,
) : DetailVm<ContactView>(studio, saved) {
    val coach = Coach(viewModelScope, ai, replies)
    override suspend fun fetch(): Loaded<ContactView> = when (val c = studio.contact(id)) {
        is Loaded.Ok -> Loaded.Ok(ContactView(
            c.value, (studio.deals() as? Loaded.Ok)?.value.orEmpty().filter { it.contactId == id },
            (docs.list() as? Loaded.Ok)?.value.orEmpty().filter { it.contactId == id || it.billTo?.contactId == id },
        ).also { coach.bind(it.contact, it.deals) }, c.cachedAt)
        Loaded.NotConnected -> Loaded.NotConnected
        is Loaded.Failed -> c
    }
    fun newDeal(title: String, valueCents: Long?, done: (Boolean) -> Unit) = change({ studio.createDeal(id, title, valueCents, DealStage.DISCOVERY) }, done)
}

data class SupplierView(
    val supplier: Supplier,
    val orders: List<app.zuri.android.domain.business.PurchaseOrder> = emptyList(),
    val items: List<app.zuri.android.domain.business.SupplierItem> = emptyList(),
    val products: List<Product> = emptyList(),
)

@HiltViewModel
class SupplierDetailViewModel @Inject constructor(saved: SavedStateHandle, studio: BusinessStudio) : DetailVm<SupplierView>(studio, saved) {
    /** What the server said when an order step failed. */
    val orderProblem = MutableStateFlow<String?>(null)

    override suspend fun fetch(): Loaded<SupplierView> = when (val s = pick(studio.suppliers()) { it.id == id }) {
        is Loaded.Ok -> Loaded.Ok(
            SupplierView(
                s.value,
                (studio.purchaseOrders() as? Loaded.Ok)?.value.orEmpty().filter { it.supplierId == id },
                (studio.supplierItems(id) as? Loaded.Ok)?.value.orEmpty(),
                (studio.products() as? Loaded.Ok)?.value.orEmpty().filter { it.tracksInventory },
            ),
            s.cachedAt,
        )
        Loaded.NotConnected -> Loaded.NotConnected
        is Loaded.Failed -> s
    }

    fun order(quantities: Map<String, Int>, now: Boolean, done: (Boolean) -> Unit) = orderStep(done) { studio.createPurchaseOrder(id, quantities, now) }
    fun advance(order: app.zuri.android.domain.business.PurchaseOrder) = orderStep {
        studio.advancePurchaseOrder(order.id, order.stage)
    }

    private fun orderStep(done: (Boolean) -> Unit = {}, step: suspend () -> app.zuri.android.domain.business.Problem) {
        if (busy.value) return
        orderProblem.value = null
        change({ step().also { orderProblem.value = it } == null }, done)
    }
}

data class ProductView(val product: Product, val history: List<app.zuri.android.domain.business.StockMovement>)

@HiltViewModel
class ProductDetailViewModel @Inject constructor(saved: SavedStateHandle, studio: BusinessStudio) : DetailVm<ProductView>(studio, saved) {
    override suspend fun fetch(): Loaded<ProductView> = when (val p = pick(studio.products()) { it.id == id }) {
        is Loaded.Ok -> Loaded.Ok(ProductView(p.value, (studio.stockHistory(id) as? Loaded.Ok)?.value.orEmpty()), p.cachedAt)
        Loaded.NotConnected -> Loaded.NotConnected
        is Loaded.Failed -> p
    }
    fun move(move: StockMove, qty: Int, reason: String?, done: (Boolean) -> Unit) = change({ studio.moveStock(id, move, qty, reason) }, done)
}

@HiltViewModel
class DealDetailViewModel @Inject constructor(
    saved: SavedStateHandle, studio: BusinessStudio, ai: app.zuri.android.domain.business.BusinessAi, replies: app.zuri.android.domain.cloud.CloudReplies,
) : DetailVm<Deal>(studio, saved) {
    val coach = Coach(viewModelScope, ai, replies)
    override suspend fun fetch(): Loaded<Deal> {
        val all = studio.deals()
        val d = pick(all) { it.id == id }
        // The coach works on the person behind the deal, with all their deals in view.
        (d as? Loaded.Ok)?.value?.contactId?.let { cid ->
            (studio.contact(cid) as? Loaded.Ok)?.value?.let { c -> coach.bind(c, (all as? Loaded.Ok)?.value.orEmpty().filter { it.contactId == cid }) }
        }
        return d
    }
    fun move(stage: DealStage) = change({ studio.moveDeal(id, stage) })
    /** [done] gets null on success, else the server's reason. */
    fun startProject(done: (String?) -> Unit) { var p: String? = null; change({ studio.startProject(id).also { p = it } == null }) { done(p) } }
}

/** One item out of a list read; a missing one reads as "no longer exists". */
internal fun <T> pick(list: Loaded<List<T>>, match: (T) -> Boolean): Loaded<T> = when (list) {
    is Loaded.Ok -> list.value.firstOrNull(match)?.let { Loaded.Ok(it, list.cachedAt) } ?: Loaded.Failed("This no longer exists")
    Loaded.NotConnected -> Loaded.NotConnected
    is Loaded.Failed -> list
}

sealed interface AskUi {
    data object Idle : AskUi
    data class Working(val question: String) : AskUi
    data class Done(val question: String, val found: app.zuri.android.domain.business.BusinessAnswer?, val advice: String?) : AskUi
}
