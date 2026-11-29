package app.zuri.android.domain.business

/**
 * Business Studio (M10), read from the owner's Zuri account. Money is in cents (ngwee) with its
 * currency; every list is what the server returned, never padded with made-up zeros (M12 rule).
 */

data class BusinessPulse(
    val cashCollectedCents: Long,
    val outstandingCents: Long,
    val inventoryValueCents: Long,
    val avgMarginPct: Double?,
    val products: Int,
    val lowStock: Int,
    val outOfStock: Int,
    val suppliers: Int,
    val lowStockItems: List<StockAlert>,
    val forecasts: List<StockoutForecast>,
)

data class StockAlert(val productId: String, val name: String, val available: Int, val minimum: Int)
data class StockoutForecast(val productId: String, val name: String, val date: String?, val orderQty: Int?)

/** "Zuri Noticed": a business signal Zuri found in conversations or records. */
data class NoticedEvent(
    val id: String, val type: String, val confidence: Double, val evidence: List<String>, val contactName: String?,
    val createdAt: String, val inBundle: Boolean,
)

/** Several actions Zuri proposes together (an order: deal → reserve stock → quotation → reminder). */
data class ActionBundle(val id: String, val contactName: String?, val summary: String, val actions: List<String>, val confidence: Double?, val detectedAt: String)

enum class CustomerTier { GOLD, SILVER, BRONZE }

data class Customer(
    val id: String, val name: String, val company: String?, val lifetimeValueCents: Long, val outstandingCents: Long,
    val purchases: Int, val products: List<String>, val lastPurchase: String?, val tier: CustomerTier, val atRisk: Boolean, val health: Int?,
)

enum class DealStage(val wire: String) {
    DISCOVERY("discovery"), QUALIFIED("qualified"), PROPOSAL("proposal"), NEGOTIATION("negotiation"), WON("closed_won"), LOST("closed_lost");
    companion object { fun of(wire: String?) = entries.firstOrNull { it.wire == wire } ?: DISCOVERY }
}

data class Deal(
    val id: String, val contactId: String?, val contactName: String?, val title: String, val stage: DealStage,
    val valueCents: Long?, val currency: String, val probability: Int?, val expectedClose: String?, val enteredStageAt: String?,
)

enum class ProjectStatus { ACTIVE, ON_HOLD, COMPLETED, CANCELLED }

data class ProjectSummary(
    val id: String, val title: String, val contactName: String?, val status: ProjectStatus, val dueDate: String?,
    val tasks: Int, val doneTasks: Int, val overdueTasks: Int, val unpaidInvoices: Int, val budgetCents: Long?, val currency: String?,
)

data class ProjectTask(val id: String, val title: String, val done: Boolean, val status: String, val dueDate: String?, val priority: String?)
data class Milestone(val id: String, val title: String, val targetDate: String?, val completed: Boolean, val paymentCents: Long?, val currency: String?, val needsApproval: Boolean, val approved: Boolean)
data class TimeEntry(val id: String, val startedAt: String, val endedAt: String?, val minutes: Int?, val note: String?)
data class Budget(val estimatedCents: Long?, val currency: String?, val invoicedCents: Long, val paidCents: Long, val purchaseCents: Long, val laborMinutes: Int)

data class ProjectDetail(
    val summary: ProjectSummary, val tasks: List<ProjectTask>, val milestones: List<Milestone>, val time: List<TimeEntry>, val budget: Budget?,
) {
    /** The timer running on this project, if any (the server allows one per person per project). */
    val running: TimeEntry? get() = time.firstOrNull { it.endedAt == null }
}

data class Product(
    val id: String, val name: String, val category: String?, val itemType: String?, val status: String,
    val priceCents: Long?, val currency: String, val stock: Int?, val available: Int?, val minimum: Int?, val incoming: Int?,
    val tracksInventory: Boolean, val marginPct: Double?,
) {
    val low: Boolean get() = tracksInventory && available != null && minimum != null && available <= minimum
}

enum class StockMove(val wire: String) { RESTOCK("restock"), SALE("sale"), ADJUSTMENT("adjustment"), WASTE("waste"), RETURN("return") }

data class Supplier(val id: String, val company: String, val contact: String?, val phone: String?, val reliability: Int?, val deliveryDays: Int?, val outstandingCents: Long?, val paymentTerms: String?)

sealed interface Loaded<out T> {
    data class Ok<T>(val value: T) : Loaded<T>
    /** Not signed in to Zuri cloud: Studio reads your business from your account. */
    data object NotConnected : Loaded<Nothing>
    data class Failed(val message: String) : Loaded<Nothing>
}

interface BusinessStudio {
    suspend fun pulse(): Loaded<BusinessPulse>
    suspend fun noticed(): Loaded<List<NoticedEvent>>
    suspend fun dismissNoticed(id: String): Boolean
    suspend fun bundles(): Loaded<List<ActionBundle>>
    suspend fun dismissBundle(id: String): Boolean
    suspend fun customers(): Loaded<List<Customer>>
    suspend fun deals(): Loaded<List<Deal>>
    suspend fun moveDeal(id: String, stage: DealStage): Boolean
    suspend fun projects(): Loaded<List<ProjectSummary>>
    suspend fun project(id: String): Loaded<ProjectDetail>
    suspend fun setTaskDone(projectId: String, taskId: String, done: Boolean): Boolean
    suspend fun addTask(projectId: String, title: String): Boolean
    suspend fun startTimer(projectId: String): Boolean
    suspend fun stopTimer(projectId: String, entryId: String): Boolean
    suspend fun products(): Loaded<List<Product>>
    suspend fun moveStock(productId: String, move: StockMove, quantity: Int, reason: String?): Boolean
    suspend fun suppliers(): Loaded<List<Supplier>>
}
