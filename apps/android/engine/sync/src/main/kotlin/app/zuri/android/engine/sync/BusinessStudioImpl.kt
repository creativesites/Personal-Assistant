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
class BusinessStudioImpl(
    private val api: CloudApi, private val account: CloudAccountStore,
    private val cache: app.zuri.android.data.local.db.CloudCacheDao? = null,
    /** Finds the phone's chat for a cloud contact (for "Open chat"). */
    private val chatFor: suspend (String) -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) : BusinessStudio {
    /** Set by [get] when the last read came from the offline copy; read by [load]. */
    private var servedFromCache: Long? = null

    /** A cloud read that saves its result, or returns the saved copy when the cloud can't be reached. */
    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): JsonElement {
        val key = path + query.entries.sortedBy { it.key }.joinToString("&", "?") { "${it.key}=${it.value}" }
        return try {
            api.getRaw(path, query).also { e -> cache?.put(app.zuri.android.data.local.db.CloudCacheEntity(key, e.toString(), now())) }
        } catch (e: java.io.IOException) {
            if (e is CloudApi.HttpError || e is CloudApi.SignedOut) throw e
            val saved = cache?.get(key) ?: throw e
            servedFromCache = minOf(servedFromCache ?: Long.MAX_VALUE, saved.savedAt)
            CloudApi.JSON.parseToJsonElement(saved.json)
        }
    }

    private suspend fun <T> load(what: String, block: suspend () -> T): Loaded<T> {
        if (account.token == null) return Loaded.NotConnected
        servedFromCache = null
        return try { val v = block(); Loaded.Ok(v, servedFromCache) } catch (e: CloudApi.SignedOut) { Loaded.NotConnected } catch (e: Exception) {
            ZuriLog.w("STUDIO", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            Loaded.Failed(if (e is CloudApi.HttpError) "Zuri cloud answered ${e.code}" else "Couldn't reach Zuri cloud")
        }
    }

    private suspend fun act(what: String, block: suspend () -> Unit): Boolean =
        if (account.token == null) false else runCatching { block() }.onFailure { ZuriLog.w("STUDIO", "${what}_failed", "detail" to (it.message ?: "").take(160)) }.isSuccess

    override suspend fun pulse() = load("pulse") {
        val ins = get("/api/studio/insights").obj
        val fin = runCatching { get("/api/studio/financial-overview").obj }.getOrNull()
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
        get("/api/business-feed", mapOf("limit" to "30")).obj["events"].arr.map { e ->
            val o = e.obj
            NoticedEvent(o.str("id")!!, o.str("eventType") ?: "", o.double("confidence") ?: 0.0, o["evidence"].arr.mapNotNull { it.prim?.contentOrNull },
                o.str("contactName"), o.str("createdAt") ?: "", o.str("status") == "bundled")
        }
    }

    override suspend fun dismissNoticed(id: String) = act("dismiss_feed") { api.sendRaw("POST", "/api/business-feed/$id/dismiss", "{}") }

    override suspend fun bundles() = load("bundles") {
        get("/api/action-bundles", mapOf("status" to "pending")).obj["bundles"].arr.map { b ->
            val o = b.obj
            ActionBundle(
                o.str("id")!!, o.str("contactName"), o.str("summary") ?: "",
                o["actions"].arr.mapNotNull { a ->
                    val ao = a.obj
                    ao.str("type")?.let { t ->
                        app.zuri.android.domain.business.BundleAction(t, ao["params"].arr.map { it.prim?.contentOrNull.orEmpty() }, ao["dependsOn"].arr.mapNotNull { it.prim?.contentOrNull?.toIntOrNull() })
                    }
                },
                o.double("confidence"), o.str("detectedAt") ?: "",
            )
        }
    }

    override suspend fun dismissBundle(id: String) = act("dismiss_bundle") { api.sendRaw("PATCH", "/api/action-bundles/$id", """{"status":"dismissed"}""") }

    override suspend fun customers() = load("customers") {
        get("/api/studio/customers").obj["customers"].arr.map { c ->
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
        get("/api/deals").obj["deals"].arr.map { d ->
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

    override suspend fun projects() = load("projects") { get("/api/projects").obj["projects"].arr.map { summary(it.obj) } }

    override suspend fun project(id: String) = load("project") {
        val r = get("/api/projects/$id").obj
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
        get("/api/products").obj["products"].arr.map { p ->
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

    override suspend fun approveBundle(bundle: ActionBundle, chosen: Set<Int>): app.zuri.android.domain.business.BundleResult {
        val state = arrayOfNulls<Boolean>(bundle.actions.size) // true done, false failed/skipped
        var done = 0; var failed = 0; var skipped = 0
        bundle.actions.forEachIndexed { i, a ->
            if (i !in chosen) return@forEachIndexed
            if (a.dependsOn.any { state.getOrNull(it) != true }) { state[i] = false; skipped++; return@forEachIndexed }
            val ok = act("bundle_${a.type}") { api.run(a) }
            state[i] = ok
            if (ok) done++ else failed++
        }
        val status = if (done == bundle.actions.size) "approved" else if (done > 0) "partially_approved" else null
        if (status != null) act("bundle_status") { api.sendRaw("PATCH", "/api/action-bundles/${bundle.id}", """{"status":"$status"}""") }
        return app.zuri.android.domain.business.BundleResult(done, failed, skipped)
    }

    override suspend fun leads() = load("leads") {
        get("/api/leads").obj["leads"].arr.map { l ->
            val o = l.obj
            app.zuri.android.domain.business.Lead(
                o.str("id")!!, o.str("name") ?: "", o.str("company"), o.str("pipelineStage"), o.int("leadScore"), o.str("customerStatus"),
                o.str("lastMessageAt"), o.str("nextAction"), o.bool("hasRequiresResponse") ?: false, o["relationship"].obj.int("healthScore"),
            )
        }.sortedByDescending { it.score ?: -1 }
    }

    override suspend fun setLeadStage(id: String, stage: String?) = act("lead_stage") { api.sendRaw("PATCH", "/api/leads/$id/stage", """{"pipelineStage":${js(stage)}}""") }

    override suspend fun createDeal(contactId: String, title: String, valueCents: Long?, stage: DealStage) = act("create_deal") {
        api.sendRaw("POST", "/api/deals", """{"contactId":${js(contactId)},"title":${js(title)},"stage":"${stage.wire}"${valueCents?.let { ""","valueCents":$it""" } ?: ""}}""")
    }

    override suspend fun createCustomer(name: String, phone: String?, company: String?) = act("create_customer") {
        api.sendRaw("POST", "/api/studio/customers", buildString {
            append("""{"name":${js(name)}""")
            if (!phone.isNullOrBlank()) append(""","phone":${js(phone)}""")
            if (!company.isNullOrBlank()) append(""","company":${js(company)}""")
            append("}")
        })
    }

    override suspend fun createProduct(name: String, priceCents: Long?, currency: String, service: Boolean, stock: Int?, minimum: Int?, category: String?, costCents: Long?, sku: String?) = act("create_product") {
        api.sendRaw("POST", "/api/products", buildString {
            append("""{"name":${js(name)},"currency":${js(currency)},"itemType":"${if (service) "service" else "product"}","trackInventory":${!service}""")
            priceCents?.let { append(""","sellingPrice":${it / 100.0}""") }
            if (!service) { stock?.let { append(""","stock":$it""") }; minimum?.let { append(""","minimumStock":$it""") } }
            if (!category.isNullOrBlank()) append(""","category":${js(category)}""")
            costCents?.let { append(""","purchaseCost":${it / 100.0}""") }
            if (!sku.isNullOrBlank()) append(""","sku":${js(sku)}""")
            append("}")
        })
    }

    override suspend fun addClient(name: String, phone: String?, email: String?, company: String?): String? = runCatching {
        val body = buildString {
            append("""{"name":${js(name.trim())}""")
            if (!phone.isNullOrBlank()) append(""","phone":${js(phone.trim())}""")
            if (!email.isNullOrBlank()) append(""","email":${js(email.trim())}""")
            if (!company.isNullOrBlank()) append(""","company":${js(company.trim())}""")
            append("}")
        }
        CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/studio/customers", body)).obj["customer"].obj.str("id")
    }.onFailure { ZuriLog.w("STUDIO", "add_client_failed", "detail" to (it.message ?: "").take(160)) }.getOrNull()

    override suspend fun createSupplier(company: String, phone: String?, contact: String?, email: String?, terms: String?) = act("create_supplier") {
        api.sendRaw("POST", "/api/suppliers", buildString {
            append("""{"company":${js(company)}""")
            if (!phone.isNullOrBlank()) append(""","phone":${js(phone)}""")
            if (!contact.isNullOrBlank()) append(""","contact":${js(contact)}""")
            if (!email.isNullOrBlank()) append(""","email":${js(email)}""")
            if (!terms.isNullOrBlank()) append(""","paymentTerms":${js(terms)}""")
            append("}")
        })
    }

    override suspend fun createProject(title: String, contactId: String?, dueDate: String?) = act("create_project") {
        api.sendRaw("POST", "/api/projects", """{"title":${js(title)}${if (contactId != null) ""","contactId":${js(contactId)}""" else ""}${if (!dueDate.isNullOrBlank()) ""","dueDate":${js(dueDate)}""" else ""}}""")
    }

    override suspend fun contact(id: String) = load("contact") {
        val r = get("/api/contacts/$id").obj
        val c = r["contact"].obj
        val rel = c["relationship"].obj
        val prof = c["profile"].obj
        fun text(e: JsonElement?): String? = when (e) {
            is JsonPrimitive -> e.contentOrNull?.takeIf { it.isNotBlank() }
            is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ").takeIf { it.isNotBlank() }
            is JsonObject -> e.values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ").takeIf { it.isNotBlank() }
            else -> null
        }
        val products = (c["products"] ?: r["products"]).arr.mapNotNull { p -> p.obj.let { it.str("productName") ?: it.str("product_name") } }
        app.zuri.android.domain.business.ContactDetail(
            c.str("id") ?: id, c.str("name") ?: c.str("customName") ?: c.str("displayName") ?: "", c.str("phoneNumber"), c.str("email"),
            c.str("company"), c.str("jobTitle"), c.str("notes"), c.str("customerStatus"), c.str("pipelineStage"), c.int("leadScore"),
            rel.int("healthScore"), rel.str("healthTrend"), text(prof["personalitySummary"]), text(prof["buyingBehaviour"]), text(prof["painPoints"]),
            c.str("lastMessageAt"), products.distinct(), chatFor(id),
        )
    }

    override suspend fun stockHistory(productId: String) = load("stock_history") {
        get("/api/products/$productId/stock-movements").obj["movements"].arr.map { m ->
            val o = m.obj
            app.zuri.android.domain.business.StockMovement(o.str("id") ?: "", o.str("movementType") ?: "", o.int("quantityDelta") ?: 0, o.int("newStock"), o.str("reason"), o.str("createdAt"), o.str("locationName"))
        }
    }

    private fun jsonOf(v: Any?): String = when (v) {
        null -> "null"; is Boolean, is Int, is Long -> v.toString(); is Double -> v.toString(); is Float -> v.toString()
        is Number -> v.toString(); else -> JsonPrimitive(v.toString()).toString()
    }

    private suspend fun attempt(what: String, block: suspend () -> Unit): app.zuri.android.domain.business.Problem {
        if (account.token == null) return "Connect Zuri cloud first"
        return try { block(); null } catch (e: CloudApi.HttpError) {
            ZuriLog.w("STUDIO", "${what}_failed", "code" to e.code)
            // The server's own words when it gives them ({"error": "..."}), else the status.
            runCatching { CloudApi.JSON.parseToJsonElement(e.body).obj.str("error") }.getOrNull() ?: "Zuri cloud answered ${e.code}"
        } catch (e: Exception) { "Couldn't reach Zuri cloud" }
    }

    override suspend fun edit(entity: app.zuri.android.domain.business.Entity, id: String, fields: Map<String, Any?>) = attempt("edit_${entity.name.lowercase()}") {
        api.sendRaw("PATCH", "${entity.path}/$id", fields.entries.joinToString(",", "{", "}") { (k, v) -> "${JsonPrimitive(k)}:${jsonOf(v)}" })
    }

    override suspend fun delete(entity: app.zuri.android.domain.business.Entity, id: String) = attempt("delete_${entity.name.lowercase()}") {
        api.sendRaw("DELETE", "${entity.path}/$id", null)
    }

    override suspend fun startProject(dealId: String) = attempt("start_project") { api.sendRaw("POST", "/api/deals/$dealId/start-project", "{}") }

    override suspend fun suppliers() = load("suppliers") {
        get("/api/suppliers").obj["suppliers"].arr.map { s ->
            val o = s.obj
            Supplier(o.str("id")!!, o.str("company") ?: "", o.str("contact"), o.str("phone") ?: o.str("whatsapp"), o.int("reliabilityScore"), o.int("averageDeliveryTime"),
                o.double("outstandingBalance")?.let { (it * 100).roundToLong() }, o.str("paymentTerms"),
                o.str("whatsapp"), o.str("email"), o.double("minimumOrder"), o.str("notes"))
        }
    }

    override suspend fun supplierItems(supplierId: String) = load("supplier_items") {
        get("/api/suppliers/$supplierId/products").obj["supplierProducts"].arr.map { p ->
            val o = p.obj
            app.zuri.android.domain.business.SupplierItem(o.str("productId")!!, o.str("productName") ?: "", o.double("cost")?.let { (it * 100).roundToLong() }, o.int("leadTimeDays"))
        }
    }

    override suspend fun purchaseOrders() = load("purchase_orders") { parsePurchaseOrders(get("/api/documents", mapOf("type" to "purchase_order"))) }

    override suspend fun createPurchaseOrder(supplierId: String, quantities: Map<String, Int>, order: Boolean) = attempt("create_purchase_order") {
        val items = quantities.filterValues { it > 0 }.entries.joinToString(",", "[", "]") { (id, q) -> """{"productId":${js(id)},"quantity":$q}""" }
        api.sendRaw("POST", "/api/purchase-orders", """{"supplierId":${js(supplierId)},"items":$items,"autoApprove":$order}""")
    }

    override suspend fun advancePurchaseOrder(id: String, stage: app.zuri.android.domain.business.OrderStage) = attempt("advance_purchase_order") {
        val step = if (stage == app.zuri.android.domain.business.OrderStage.DRAFT) "approve" else "receive"
        api.sendRaw("POST", "/api/purchase-orders/$id/$step", "{}")
    }
}

internal fun parsePurchaseOrders(json: JsonElement): List<app.zuri.android.domain.business.PurchaseOrder> = json.obj["documents"].arr.map { d ->
    val o = d.obj
    app.zuri.android.domain.business.PurchaseOrder(
        o.str("id")!!, o.str("documentNumber") ?: "", o.str("supplierId"),
        when (o.str("status")) {
            "draft", "generated" -> app.zuri.android.domain.business.OrderStage.DRAFT
            "sent", "viewed", "downloaded" -> app.zuri.android.domain.business.OrderStage.ORDERED
            "accepted" -> app.zuri.android.domain.business.OrderStage.RECEIVED
            else -> app.zuri.android.domain.business.OrderStage.CLOSED
        },
        o.long("totalCents") ?: 0, o.str("currency") ?: "ZMW",
        o["structuredData"].obj["items"].arr.mapNotNull { line ->
            val l = line.obj
            l.str("description")?.let { name -> "${l.int("quantity") ?: 1} × $name" }
        },
        o.str("createdAt"),
    )
}

// ── approving bundles (port of apps/web/src/lib/action-executor.ts) ─────────
private fun js(v: String?) = if (v.isNullOrBlank()) "null" else JsonPrimitive(v).toString()

/** Runs one bundle step against the API, exactly as the web does. */
internal suspend fun CloudApi.run(a: app.zuri.android.domain.business.BundleAction) {
    fun p(i: Int) = a.params.getOrNull(i).orEmpty()
    when (a.type) {
        "create_deal" -> sendRaw("POST", "/api/deals", """{"contactId":${js(p(0))},"title":${js("Order: ${p(3)}× ${p(2)}")},"stage":"proposal","productIds":[${js(p(1))}]}""")
        "reserve_stock" -> sendRaw("POST", "/api/products/${p(0)}/reserve", """{"quantity":${p(2).toIntOrNull() ?: 1},"reason":"Reserved for detected order"}""")
        "generate_document" -> {
            val created = sendRaw("POST", "/api/documents/ai-generate", """{"contactId":${js(p(1))},"documentType":${js(p(0))},"instruction":${js(p(2))}}""")
            val id = CloudApi.JSON.parseToJsonElement(created).obj["document"].obj.str("id") ?: error("no document id")
            sendRaw("POST", "/api/documents/$id/generate", "{}")
        }
        "reminder" -> sendRaw("POST", "/api/calendar/events", """{"title":${js(p(0))},"eventDate":${js(p(1))},"eventType":"reminder"}""")
        "create_product" -> sendRaw("POST", "/api/products", buildString {
            append("""{"name":${js(p(0))},"status":"secondary","trackInventory":false""")
            if (p(1).isNotBlank()) append(""","category":${js(p(1))}""")
            p(2).toDoubleOrNull()?.let { append(""","sellingPrice":$it""") }
            if (p(3).isNotBlank()) append(""","currency":${js(p(3))}""")
            append("}")
        })
        "create_supplier" -> sendRaw("POST", "/api/suppliers", """{"company":${js(p(0))}}""")
        "create_career_opportunity" -> sendRaw("POST", "/api/career/opportunities", buildString {
            append("""{"title":${js(p(1))},"category":${js(p(3).ifBlank { "job" })},"source":"whatsapp_detected"""")
            if (p(0).isNotBlank()) append(""","contactId":${js(p(0))}""")
            if (p(2).isNotBlank()) append(""","companyOrOrg":${js(p(2))}""")
            if (p(4) == "true" || p(4) == "false") append(""","isRemote":${p(4)}""")
            append("}")
        })
        "start_project" -> sendRaw("POST", "/api/deals/${p(0)}/start-project", "{}")
        "advance_deal_stage" -> sendRaw("PATCH", "/api/deals/${p(0)}", """{"stage":${js(p(1))}}""")
        else -> error("unknown action ${a.type}")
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
