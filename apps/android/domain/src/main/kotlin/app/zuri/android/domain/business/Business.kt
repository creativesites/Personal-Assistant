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

/** One step of a bundle, in the server's {type, params, dependsOn} shape (web action-executor.ts). */
data class BundleAction(val type: String, val params: List<String>, val dependsOn: List<Int> = emptyList()) {
    /** What the step does, in the owner's words. */
    fun label(): String {
        fun p(i: Int) = params.getOrNull(i).orEmpty()
        return when (type) {
            "create_deal" -> "Create deal: ${p(3)}× ${p(2)}"
            "reserve_stock" -> "Reserve ${p(2)}× ${p(1)} in stock"
            "generate_document" -> "Draft a ${p(0).replace('_', ' ')}"
            "reminder" -> "Reminder: ${p(0)} (${p(1).take(10)})"
            "create_product" -> "Add \"${p(0)}\" to the catalog (hidden until you promote it)"
            "create_supplier" -> "Add supplier: ${p(0)}"
            "create_career_opportunity" -> if (p(2).isNotBlank()) "Track opportunity: ${p(1)} at ${p(2)}" else "Track opportunity: ${p(1)}"
            "start_project" -> "Start a project for \"${p(2)}\""
            "advance_deal_stage" -> "Move the deal to ${p(1).replace('_', ' ')}"
            else -> type.replace('_', ' ')
        }
    }
}

/** Several actions Zuri proposes together (an order: deal → reserve stock → quotation → reminder). */
data class ActionBundle(val id: String, val contactName: String?, val summary: String, val actions: List<BundleAction>, val confidence: Double?, val detectedAt: String)

/** What happened when the owner approved some of a bundle's steps. */
data class BundleResult(val done: Int, val failed: Int, val skipped: Int)

data class Lead(
    val id: String, val name: String, val company: String?, val stage: String?, val score: Int?, val status: String?,
    val lastMessageAt: String?, val nextAction: String?, val needsReply: Boolean, val health: Int?,
)

/** contacts.pipeline_stage, in order. */
val LEAD_STAGES = listOf("new_lead", "contacted", "qualified", "proposal", "negotiation", "won", "lost")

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

data class Supplier(
    val id: String, val company: String, val contact: String?, val phone: String?, val reliability: Int?, val deliveryDays: Int?,
    val outstandingCents: Long?, val paymentTerms: String?,
    val whatsapp: String? = null, val email: String? = null, val minimumOrder: Double? = null, val notes: String? = null,
)

/** A person's full business record (customers and leads are both contacts on the server). */
data class ContactDetail(
    val id: String, val name: String, val phone: String?, val email: String?, val company: String?, val jobTitle: String?,
    val notes: String?, val customerStatus: String?, val stage: String?, val score: Int?, val health: Int?, val trend: String?,
    val summary: String?, val buying: String?, val painPoints: String?, val lastMessageAt: String?,
    /** What they bought, asked about or were quoted. */
    val products: List<String>,
    /** The chat with them on this phone, when there is one. */
    val conversationId: String?,
)

/** What a supplier can source, and at what price. */
data class SupplierItem(val productId: String, val name: String, val costCents: Long?, val leadDays: Int?)

/** A purchase order's life: written, ordered (stock counts as incoming), then received onto the shelf. */
enum class OrderStage { DRAFT, ORDERED, RECEIVED, CLOSED }

data class PurchaseOrder(
    val id: String, val number: String, val supplierId: String?, val stage: OrderStage, val totalCents: Long, val currency: String,
    val lines: List<String>, val createdAt: String?,
)

data class StockMovement(val id: String, val type: String, val delta: Int, val after: Int?, val reason: String?, val at: String?, val location: String?)

/** What can be edited or deleted from the phone, and where it lives on the server. */
enum class Entity(val path: String) { CONTACT("/api/contacts"), SUPPLIER("/api/suppliers"), PRODUCT("/api/products"), DEAL("/api/deals"), PROJECT("/api/projects") }

/** null when the server accepted it; otherwise what it said, for the owner. */
typealias Problem = String?

sealed interface Loaded<out T> {
    /** [cachedAt] is set when the cloud couldn't be reached and this is the last saved copy. */
    data class Ok<T>(val value: T, val cachedAt: Long? = null) : Loaded<T>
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
    suspend fun supplierItems(supplierId: String): Loaded<List<SupplierItem>> = Loaded.Ok(emptyList())
    suspend fun purchaseOrders(): Loaded<List<PurchaseOrder>> = Loaded.Ok(emptyList())
    /** [quantities] by product id. [order] places it at once (stock counts as incoming); otherwise it stays a draft. Nothing is sent to the supplier. */
    suspend fun createPurchaseOrder(supplierId: String, quantities: Map<String, Int>, order: Boolean): Problem = "Not available"
    /** Moves a draft to ordered, or an ordered one to received. */
    suspend fun advancePurchaseOrder(id: String, stage: OrderStage): Problem = "Not available"

    /** Runs the chosen steps in order; a step whose prerequisite wasn't done is skipped, never forced. */
    suspend fun approveBundle(bundle: ActionBundle, chosen: Set<Int>): BundleResult
    suspend fun leads(): Loaded<List<Lead>>
    suspend fun setLeadStage(id: String, stage: String?): Boolean
    suspend fun createDeal(contactId: String, title: String, valueCents: Long?, stage: DealStage): Boolean
    suspend fun createCustomer(name: String, phone: String?, company: String?): Boolean
    /** Adds a client and returns its id (for picking them straight away). */
    suspend fun addClient(name: String, phone: String?, email: String?, company: String?): String? = null
    suspend fun createProduct(
        name: String, priceCents: Long?, currency: String, service: Boolean, stock: Int?, minimum: Int?,
        category: String? = null, costCents: Long? = null, sku: String? = null,
    ): Boolean
    suspend fun createSupplier(company: String, phone: String?, contact: String? = null, email: String? = null, terms: String? = null): Boolean
    suspend fun createProject(title: String, contactId: String?, dueDate: String?): Boolean

    suspend fun contact(id: String): Loaded<ContactDetail>
    suspend fun stockHistory(productId: String): Loaded<List<StockMovement>>
    /** PATCHes the given fields (server names, e.g. "sellingPrice", "paymentTerms"); null values clear. */
    suspend fun edit(entity: Entity, id: String, fields: Map<String, Any?>): Problem
    suspend fun delete(entity: Entity, id: String): Problem
    /** For a won deal: creates its delivery project (or returns the one already made). */
    suspend fun startProject(dealId: String): Problem
}
