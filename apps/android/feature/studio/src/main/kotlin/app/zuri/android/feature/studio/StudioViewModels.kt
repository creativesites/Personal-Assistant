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

/** A screen's data: loading, then what the cloud returned (or why it couldn't). */
sealed interface Ui<out T> {
    data object Loading : Ui<Nothing>
    data class Ready<T>(val value: T) : Ui<T>
    data object NotConnected : Ui<Nothing>
    data class Failed(val message: String) : Ui<Nothing>
}

internal fun <T> Loaded<T>.ui(): Ui<T> = when (this) {
    is Loaded.Ok -> Ui.Ready(value)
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

data class Hub(val pulse: BusinessPulse?, val bundles: List<ActionBundle>, val noticed: List<NoticedEvent>)

@HiltViewModel
class StudioHubViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<Hub>() {
    override suspend fun fetch(): Loaded<Hub> {
        val pulse = studio.pulse()
        if (pulse is Loaded.NotConnected) return Loaded.NotConnected
        val bundles = (studio.bundles() as? Loaded.Ok)?.value.orEmpty()
        val noticed = (studio.noticed() as? Loaded.Ok)?.value.orEmpty()
        val p = (pulse as? Loaded.Ok)?.value
        if (p == null && pulse is Loaded.Failed && bundles.isEmpty() && noticed.isEmpty()) return pulse
        return Loaded.Ok(Hub(p, bundles, noticed))
    }
    fun dismissNoticed(id: String) = change({ studio.dismissNoticed(id) })
    fun dismissBundle(id: String) = change({ studio.dismissBundle(id) })
}

@HiltViewModel
class CustomersViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Customer>>() {
    override suspend fun fetch() = studio.customers()
}

@HiltViewModel
class DealsViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Deal>>() {
    override suspend fun fetch() = studio.deals()
    fun move(deal: Deal, stage: DealStage) = change({ studio.moveDeal(deal.id, stage) })
}

@HiltViewModel
class ProjectsViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<ProjectSummary>>() {
    override suspend fun fetch() = studio.projects()
}

@HiltViewModel
class ProjectViewModel @Inject constructor(saved: SavedStateHandle, private val studio: BusinessStudio) : StudioVm<ProjectDetail>() {
    private val id: String = checkNotNull(saved.get<String>("id"))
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
}

@HiltViewModel
class SuppliersViewModel @Inject constructor(private val studio: BusinessStudio) : StudioVm<List<Supplier>>() {
    override suspend fun fetch() = studio.suppliers()
}
