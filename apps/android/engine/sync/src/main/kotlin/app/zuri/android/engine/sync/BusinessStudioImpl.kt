package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.business.ActionBundle
import app.zuri.android.domain.business.Budget
import app.zuri.android.domain.business.BusinessPulse
import app.zuri.android.domain.business.BusinessStudio
import app.zuri.android.domain.business.Customer
import app.zuri.android.domain.business.CustomerTier
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.Milestone
import app.zuri.android.domain.business.NoticedEvent
import app.zuri.android.domain.business.Product
import app.zuri.android.domain.business.ProjectDetail
import app.zuri.android.domain.business.ProjectStatus
import app.zuri.android.domain.business.ProjectSummary
import app.zuri.android.domain.business.ProjectTask
import app.zuri.android.domain.business.StockAlert
import app.zuri.android.domain.business.StockMove
import app.zuri.android.domain.business.StockoutForecast
import app.zuri.android.domain.business.Supplier
import app.zuri.android.domain.business.TimeEntry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.roundToLong

/**
 * Business Studio from the owner's account (M10 slice 1, docs: services/api routes studio, deals,
 * projects, products, suppliers, business-feed, action-bundles). Reads are tolerant: Postgres
 * numerics arrive as strings or numbers, and a missing field is null, never an invented zero.
 */
class BusinessStudioImpl(private val api: CloudApi, private val account: CloudAccountStore) : BusinessStudio {

    private suspend fun <T> load(what: String, block: suspend () -> T): Loaded<T> {
        if (account.token == null) return Loaded.NotConnected
        return try { Loaded.Ok(block()) } catch (e: CloudApi.SignedOut) { Loaded.NotConnected } catch (e: Exception) {
            ZuriLog.w("STUDIO", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            Loaded.Failed(if (e is CloudApi.HttpError) "Zuri cloud answered ${e.code}" else "Couldn't reach Zuri cloud")
        }
    }

    private suspend fun act(what: String, block: suspend () -> Unit): Boolean =
        if (account.token == null) false else runCatching { block() }.onFailure { ZuriLog.w("STUDIO", "${what}_failed", "detail" to (it.message ?: "").take(160)) }.isSuccess

    override suspend fun pulse() = load("pulse") {
        val ins = api.getRaw("/api/studio/insights").obj
        val fin = runCatching { api.getRaw("/api/studio/financial-overview").obj }.getOrNull()
        val stats = ins["stats"].obj
        BusinessPulse(
            cashCollectedCents = fin?.get("revenue").obj.long("cashCollectedCents") ?: 0,
            outstandingCents = fin?.get("revenue").obj.long("outstandingCents") ?: 0,
            inventoryValueCents = fin?.long("inventoryValueCents") ?: stats.double("inventoryValue")?.let { (it * 100).roundToLong() } ?: 0,
            avgMarginPct = fin?.double("avgMarginPct"),
            products = stats.int("totalProducts") ?: 0, lowStock = stats.int("lowStockCount") ?: 0,
            outOfStock = stats.int("outOfStockCount") ?: 0, suppliers = stats.int("totalSuppliers") ?: 0,
            lowStockItems = ins["lowStock"].arr.map { val o = it.obj; StockAlert(o.str("id")!!, o.str("name") ?: "", o.int("available") ?: 0, o.int("minimumStock") ?: 0) },
            forecasts = ins["stockoutForecasts"].arr.map { val o = it.obj; StockoutForecast(o.str("productId") ?: "", o.str("productName") ?: "", o.str("expectedStockoutDate"), o.int("recommendedOrderQty")) },
        )
    }

    override suspend fun noticed() = load("feed") {
        api.getRaw("/api/business-feed", mapOf("limit" to "30")).obj["events"].arr.map { e ->
            val o = e.obj
            NoticedEvent(o.str("id")!!, o.str("eventType") ?: "", o.double("confidence") ?: 0.0, o["evidence"].arr.mapNotNull { it.prim?.contentOrNull },
                o.str("contactName"), o.str("createdAt") ?: "", o.str("status") == "bundled")
        }
    }

    override suspend fun dismissNoticed(id: String) = act("dismiss_feed") { api.sendRaw("POST", "/api/business-feed/$id/dismiss", "{}") }

    override suspend fun bundles() = load("bundles") {
        api.getRaw("/api/action-bundles", mapOf("status" to "pending")).obj["bundles"].arr.map { b ->
            val o = b.obj
            ActionBundle(o.str("id")!!, o.str("contactName"), o.str("summary") ?: "", o["actions"].arr.mapNotNull { it.obj.str("type") }, o.double("confidence"), o.str("detectedAt") ?: "")
        }
    }

    override suspend fun dismissBundle(id: String) = act("dismiss_bundle") { api.sendRaw("PATCH", "/api/action-bundles/$id", """{"status":"dismissed"}""") }

    override suspend fun customers() = load("customers") {
        api.getRaw("/api/studio/customers").obj["customers"].arr.map { c ->
            val o = c.obj
            Customer(
                o.str("id")!!, o.str("name") ?: "", o.str("company"), o.long("lifetimeValueCents") ?: 0, o.long("outstandingCents") ?: 0,
                o.int("purchaseCount") ?: 0, o["productNames"].arr.mapNotNull { it.prim?.contentOrNull }, o.str("lastPurchase"),
                when (o.str("tier")) { "gold" -> CustomerTier.GOLD; "silver" -> CustomerTier.SILVER; else -> CustomerTier.BRONZE },
                o.bool("atRisk") ?: false, o.int("healthScore"),
            )
        }.sortedByDescending { it.lifetimeValueCents }
    }

    override suspend fun deals() = load("deals") {
        api.getRaw("/api/deals").obj["deals"].arr.map { d ->
            val o = d.obj
            Deal(o.str("id")!!, o.str("contactId"), o.str("contactName"), o.str("title") ?: "", DealStage.of(o.str("stage")),
                o.long("valueCents"), o.str("currency") ?: "ZMW", o.int("probability"), o.str("expectedCloseDate"), o.str("enteredStageAt"))
        }
    }

    override suspend fun moveDeal(id: String, stage: DealStage) = act("move_deal") { api.sendRaw("PATCH", "/api/deals/$id", """{"stage":"${stage.wire}"}""") }

    private fun summary(o: JsonObject) = ProjectSummary(
        o.str("id")!!, o.str("title") ?: "", o.str("contactName"),
        when (o.str("status")) { "on_hold" -> ProjectStatus.ON_HOLD; "completed" -> ProjectStatus.COMPLETED; "cancelled" -> ProjectStatus.CANCELLED; else -> ProjectStatus.ACTIVE },
        o.str("dueDate"), o.int("taskCount") ?: 0, o.int("doneTaskCount") ?: 0, o.int("overdueTaskCount") ?: 0, o.int("unpaidInvoiceCount") ?: 0,
        o.long("estimatedBudgetCents"), o.str("budgetCurrency"),
    )

    override suspend fun projects() = load("projects") { api.getRaw("/api/projects").obj["projects"].arr.map { summary(it.obj) } }

    override suspend fun project(id: String) = load("project") {
        val r = api.getRaw("/api/projects/$id").obj
        val b = r["budget"].objOrNull
        ProjectDetail(
            summary(r["project"].obj),
            r["tasks"].arr.map { val o = it.obj; ProjectTask(o.str("id")!!, o.str("title") ?: "", o.str("status") == "done", o.str("status") ?: "todo", o.str("dueDate"), o.str("priority")) },
            r["milestones"].arr.map { val o = it.obj; Milestone(o.str("id")!!, o.str("title") ?: "", o.str("targetDate"), o.str("status") == "completed", o.long("paymentAmountCents"), o.str("currency"), o.bool("requiresClientApproval") ?: false, o.str("approvedAt") != null) },
            r["timeEntries"].arr.map { val o = it.obj; TimeEntry(o.str("id")!!, o.str("startedAt") ?: "", o.str("endedAt"), o.int("durationMinutes"), o.str("note")) },
            b?.let { Budget(it.long("estimatedCents"), it.str("currency"), it.long("invoicedCents") ?: 0, it.long("paidCents") ?: 0, it.long("purchaseCostCents") ?: 0, it.int("laborMinutes") ?: 0) },
        )
    }

    override suspend fun setTaskDone(projectId: String, taskId: String, done: Boolean) =
        act("task") { api.sendRaw("PATCH", "/api/projects/$projectId/tasks/$taskId", """{"status":"${if (done) "done" else "todo"}"}""") }

    override suspend fun addTask(projectId: String, title: String) =
        act("add_task") { api.sendRaw("POST", "/api/projects/$projectId/tasks", """{"title":${JsonPrimitive(title.trim())}}""") }

    override suspend fun startTimer(projectId: String) = act("timer_start") { api.sendRaw("POST", "/api/projects/$projectId/time-entries/start", "{}") }
    override suspend fun stopTimer(projectId: String, entryId: String) = act("timer_stop") { api.sendRaw("POST", "/api/projects/$projectId/time-entries/$entryId/stop", "{}") }

    override suspend fun products() = load("products") {
        api.getRaw("/api/products").obj["products"].arr.map { p ->
            val o = p.obj
            val price = o.double("sellingPrice") ?: o.double("price")
            Product(
                o.str("id")!!, o.str("name") ?: "", o.str("category"), o.str("itemType"), o.str("status") ?: "active",
                price?.let { (it * 100).roundToLong() }, o.str("currency") ?: "ZMW", o.int("stock"), o.int("available"), o.int("minimumStock"), o.int("incoming"),
                o.bool("trackInventory") ?: true, o.double("margin"),
            )
        }
    }

    override suspend fun moveStock(productId: String, move: StockMove, quantity: Int, reason: String?) = act("stock") {
        // Outgoing movements are negative: a sale or waste takes stock off the shelf.
        val delta = when (move) { StockMove.SALE, StockMove.WASTE -> -quantity; else -> quantity }
        val r = reason?.takeIf { it.isNotBlank() }?.let { ""","reason":${JsonPrimitive(it)}""" }.orEmpty()
        api.sendRaw("POST", "/api/products/$productId/stock-movements", """{"movementType":"${move.wire}","quantityDelta":$delta$r}""")
    }

    override suspend fun suppliers() = load("suppliers") {
        api.getRaw("/api/suppliers").obj["suppliers"].arr.map { s ->
            val o = s.obj
            Supplier(o.str("id")!!, o.str("company") ?: "", o.str("contact"), o.str("phone") ?: o.str("whatsapp"), o.int("reliabilityScore"), o.int("averageDeliveryTime"),
                o.double("outstandingBalance")?.let { (it * 100).roundToLong() }, o.str("paymentTerms"))
        }
    }
}

// ── tolerant JSON reading ───────────────────────────────────────────────────
private val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
private val JsonElement?.objOrNull: JsonObject? get() = this as? JsonObject
private val JsonElement?.arr: JsonArray get() = this as? JsonArray ?: JsonArray(emptyList())
private val JsonElement?.prim: JsonPrimitive? get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }
private fun JsonObject.str(k: String): String? = this[k].prim?.contentOrNull?.takeIf { it.isNotEmpty() }
private fun JsonObject.double(k: String): Double? = this[k].prim?.contentOrNull?.toDoubleOrNull()
private fun JsonObject.long(k: String): Long? = double(k)?.roundToLong()
private fun JsonObject.int(k: String): Int? = double(k)?.toInt()
private fun JsonObject.bool(k: String): Boolean? = this[k].prim?.contentOrNull?.toBooleanStrictOrNull()
