package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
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
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Business documents from the owner's account (M11; services/api routes/documents.ts). PDFs are
 * rendered by the server from the same @zuri/pdf-templates the web uses, downloaded into
 * [pdfDir] (app cache) only to view or share, and removed when the phone disconnects.
 */
class DocumentsImpl(
    private val api: CloudApi, private val account: CloudAccountStore, private val pdfDir: File,
    private val cache: app.zuri.android.data.local.db.CloudCacheDao? = null,
    private val apiBase: String,
) : Documents {

    private suspend fun <T> load(what: String, block: suspend () -> T): Loaded<T> {
        if (account.token == null) return Loaded.NotConnected
        return try { Loaded.Ok(block()) } catch (e: CloudApi.SignedOut) { Loaded.NotConnected } catch (e: Exception) {
            ZuriLog.w("DOCS", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            Loaded.Failed(if (e is CloudApi.HttpError) serverError(e) else "Couldn't reach Zuri cloud")
        }
    }

    private fun serverError(e: CloudApi.HttpError): String =
        runCatching { (CloudApi.JSON.parseToJsonElement(e.body) as JsonObject)["error"]?.let { (it as JsonPrimitive).contentOrNull } }.getOrNull()
            ?: "Zuri cloud answered ${e.code}"

    /** A write that returns a document. */
    private suspend fun write(what: String, block: suspend () -> String): DocResult {
        if (account.token == null) return DocResult.Failed("Connect Zuri cloud first")
        return try {
            val body = CloudApi.JSON.parseToJsonElement(block()).obj
            DocResult.Ok(doc(body["document"].obj))
        } catch (e: CloudApi.HttpError) {
            ZuriLog.w("DOCS", "${what}_failed", "code" to e.code); DocResult.Failed(serverError(e))
        } catch (e: Exception) {
            ZuriLog.w("DOCS", "${what}_failed", "detail" to (e.message ?: "").take(160)); DocResult.Failed("Couldn't reach Zuri cloud")
        }
    }

    /** A write with no document back; null = done. */
    private suspend fun act(what: String, block: suspend () -> Unit): String? {
        if (account.token == null) return "Connect Zuri cloud first"
        return try { block(); null } catch (e: CloudApi.HttpError) { ZuriLog.w("DOCS", "${what}_failed", "code" to e.code); serverError(e) } catch (e: Exception) { "Couldn't reach Zuri cloud" }
    }

    override suspend fun list() = load("list") {
        val key = "/api/documents"
        val json = try {
            api.getRaw(key).also { cache?.put(app.zuri.android.data.local.db.CloudCacheEntity(key, it.toString(), System.currentTimeMillis())) }
        } catch (e: java.io.IOException) {
            if (e is CloudApi.HttpError) throw e
            cache?.get(key)?.let { CloudApi.JSON.parseToJsonElement(it.json) } ?: throw e
        }
        json.obj["documents"].arr.map { doc(it.obj) }
    }

    override suspend fun get(id: String) = load("get") {
        val r = api.getRaw("/api/documents/$id").obj
        doc(r["document"].obj) to r["events"].arr.map { e -> DocEvent(e.obj.str("eventType") ?: "", e.obj.str("occurredAt")) }
    }

    override suspend fun versions(id: String) = runCatching { api.getRaw("/api/documents/$id/versions").obj["versions"].arr.map { doc(it.obj) } }.getOrDefault(emptyList())

    override suspend fun create(draft: DocDraft) = write("create") { api.sendRaw("POST", "/api/documents", body(draft, creating = true)) }
    override suspend fun update(id: String, draft: DocDraft) = write("update") { api.sendRaw("PATCH", "/api/documents/$id", body(draft, creating = false)) }

    override suspend fun draftWithAi(type: DocType, contactId: String, instruction: String) = write("ai") {
        api.sendRaw("POST", "/api/documents/ai-generate", buildJsonObject {
            put("contactId", contactId); put("documentType", type.wire); put("instruction", instruction.trim())
        }.toString())
    }

    override suspend fun delete(id: String) = act("delete") { api.sendRaw("DELETE", "/api/documents/$id", null) }
    override suspend fun setStatus(id: String, status: DocStatus) = write("status") { api.sendRaw("POST", "/api/documents/$id/status", """{"status":"${status.wire}"}""") }
    override suspend fun convert(id: String) = write("convert") { api.sendRaw("POST", "/api/documents/$id/convert", "{}") }
    override suspend fun revise(id: String) = write("revise") { api.sendRaw("POST", "/api/documents/$id/revise", "{}") }
    override suspend fun duplicate(id: String) = write("duplicate") { api.sendRaw("POST", "/api/documents/$id/duplicate", "{}") }
    override suspend fun render(id: String) = act("render") { api.sendRaw("POST", "/api/documents/$id/generate", "{}") }

    override suspend fun pdf(id: String): Result<String> {
        if (account.token == null) return Result.failure(IllegalStateException("Connect Zuri cloud first"))
        pdfDir.mkdirs()
        val out = File(pdfDir, "$id.pdf")
        suspend fun fetch() = api.downloadMedia("/api/documents/$id/pdf") { input -> out.outputStream().use { input.copyTo(it) } }
        return try {
            try { fetch() } catch (e: CloudApi.HttpError) {
                if (e.code != 404) throw e
                // Not rendered yet: render on the server, then fetch.
                api.sendRaw("POST", "/api/documents/$id/generate", "{}")
                fetch()
            }
            Result.success(out.absolutePath)
        } catch (e: CloudApi.HttpError) {
            out.delete(); Result.failure(IllegalStateException(serverError(e)))
        } catch (e: Exception) {
            out.delete(); Result.failure(IllegalStateException("Couldn't download the PDF"))
        }
    }

    override suspend fun sendOnWhatsApp(id: String, caption: String?, toContactId: String?) = act("send") {
        api.sendRaw("POST", "/api/documents/$id/send", buildJsonObject {
            caption?.takeIf { it.isNotBlank() }?.let { put("caption", it) }
            toContactId?.let { put("toContactId", it) }
        }.toString())
    }

    override suspend fun chatHistory(id: String) = runCatching {
        api.getRaw("/api/documents/$id/chat").obj["messages"].arr.map { m -> (m.obj.str("role") ?: "assistant") to (m.obj.str("content") ?: "") }
    }.getOrDefault(emptyList())

    override suspend fun chat(id: String, instruction: String): Result<String> = try {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/documents/$id/chat", buildJsonObject { put("instruction", instruction.trim()) }.toString())).obj
        Result.success(r.str("reply") ?: "Done.")
    } catch (e: CloudApi.HttpError) { Result.failure(IllegalStateException(serverError(e))) } catch (e: Exception) { Result.failure(IllegalStateException("Couldn't reach Zuri cloud")) }

    override suspend fun quality(id: String) = runCatching {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/documents/$id/quality-check", "{}")).obj
        QualityReport(r.int("score") ?: 0, r["issues"].arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }, r.str("recommendation"))
    }.getOrNull()

    override suspend fun templates() = runCatching {
        api.getRaw("/api/document-templates").obj["templates"].arr.map { t ->
            val o = t.obj; DocTemplate(o.str("id")!!, o.str("name") ?: "", o.str("layoutKey"), o.bool("isSystem") ?: false)
        }
    }.getOrDefault(emptyList())

    override suspend fun profiles() = runCatching {
        api.getRaw("/api/business-profiles").obj["profiles"].arr.map { p ->
            val o = p.obj
            BrandProfile(o.str("id")!!, o.str("name") ?: o.str("companyName") ?: "", o.str("companyName"), o.bool("isDefault") ?: false,
                o.str("defaultCurrency"), o.double("defaultTaxRate") ?: 0.0, o.str("defaultTerms"))
        }
    }.getOrDefault(emptyList())

    override suspend fun companies() = runCatching {
        api.getRaw("/api/business-profiles").obj["profiles"].arr.map { company(it.obj) }
    }.getOrDefault(emptyList())

    private fun company(o: JsonObject): app.zuri.android.domain.documents.CompanyProfile {
        val bank = o["bankDetails"].obj; val momo = o["mobileMoney"].obj
        return app.zuri.android.domain.documents.CompanyProfile(
            id = o.str("id"), name = o.str("name") ?: o.str("companyName").orEmpty(), companyName = o.str("companyName").orEmpty(), tagline = o.str("tagline").orEmpty(),
            phone = o.str("phone").orEmpty(), email = o.str("email").orEmpty(), website = o.str("website").orEmpty(), address = o.str("address").orEmpty(),
            taxId = o.str("taxId").orEmpty(), registrationNumber = o.str("registrationNumber").orEmpty(),
            bankName = bank.str("bankName").orEmpty(), accountName = bank.str("accountName").orEmpty(), accountNumber = bank.str("accountNumber").orEmpty(), branchCode = bank.str("branchCode").orEmpty(),
            momoProvider = momo.str("provider").orEmpty(), momoNumber = momo.str("number").orEmpty(),
            currency = o.str("defaultCurrency") ?: "ZMW", taxRate = o.double("defaultTaxRate") ?: 0.0, terms = o.str("defaultTerms").orEmpty(),
            paymentInstructions = o.str("paymentInstructions").orEmpty(), footer = o.str("footerText").orEmpty(), logoUrl = o.str("logoUrl"), isDefault = o.bool("isDefault") ?: false,
        )
    }

    override suspend fun saveCompany(c: app.zuri.android.domain.documents.CompanyProfile): Result<app.zuri.android.domain.documents.CompanyProfile> = try {
        val body = buildJsonObject {
            put("name", c.name.ifBlank { c.companyName }); put("companyName", c.companyName.ifBlank { c.name })
            fun opt(k: String, v: String) { if (v.isNotBlank()) put(k, v.trim()) }
            opt("tagline", c.tagline); opt("phone", c.phone); opt("email", c.email); opt("website", c.website); opt("address", c.address)
            opt("taxId", c.taxId); opt("registrationNumber", c.registrationNumber); opt("defaultTerms", c.terms); opt("paymentInstructions", c.paymentInstructions); opt("footerText", c.footer)
            put("defaultCurrency", c.currency.ifBlank { "ZMW" }.uppercase().take(3)); put("defaultTaxRate", c.taxRate)
            put("bankDetails", buildJsonObject { opt("bankName", c.bankName); opt("accountName", c.accountName); opt("accountNumber", c.accountNumber); opt("branchCode", c.branchCode) })
            put("mobileMoney", buildJsonObject { opt("provider", c.momoProvider); opt("number", c.momoNumber) })
        }.toString()
        val raw = if (c.id == null) api.sendRaw("POST", "/api/business-profiles", body) else api.sendRaw("PATCH", "/api/business-profiles/${c.id}", body)
        val o = CloudApi.JSON.parseToJsonElement(raw).obj
        Result.success(company((o["profile"] as? JsonObject) ?: o))
    } catch (e: CloudApi.HttpError) { Result.failure(IllegalStateException(serverError(e))) } catch (e: Exception) { Result.failure(IllegalStateException("Couldn't reach Zuri cloud")) }

    override suspend fun setDefaultCompany(id: String) = runCatching { api.sendRaw("POST", "/api/business-profiles/$id/set-default", "{}") }.isSuccess
    override suspend fun deleteCompany(id: String) = act("delete_company") { api.sendRaw("DELETE", "/api/business-profiles/$id", null) }
    override suspend fun uploadLogo(id: String, bytes: ByteArray, mime: String) =
        runCatching { api.uploadFile("/api/business-profiles/$id/assets", mapOf("type" to "logo"), "file", if (mime.contains("png")) "logo.png" else "logo.jpg", mime, bytes) }
            .onFailure { ZuriLog.w("DOCS", "logo_failed", "detail" to (it.message ?: "").take(120)) }.isSuccess
    override suspend fun logo(id: String) = runCatching { api.getBytes("/api/documents/assets/$id/logo") }.getOrNull()

    override suspend fun addressees(query: String) = runCatching {
        api.getRaw("/api/documents/addressees", mapOf("q" to query, "limit" to "20")).obj["addressees"].arr.mapNotNull { a ->
            val o = a.obj
            o.str("name")?.let { app.zuri.android.domain.documents.BillTo(it, o.str("company"), o.str("email"), o.str("phone"), o.str("address"), o.str("contactId")) }
        }
    }.getOrDefault(emptyList())

    override fun shareLink(token: String) = "$apiBase/api/documents/shared/$token"

    // ── mapping ─────────────────────────────────────────────────────────────

    private fun body(d: DocDraft, creating: Boolean): String = buildJsonObject {
        if (creating) put("documentType", d.type.wire)
        d.title?.takeIf { it.isNotBlank() }?.let { put("title", it) }
        put("currency", d.currency)
        put("items", buildJsonArray {
            d.items.forEach { i ->
                add(buildJsonObject {
                    put("description", i.description); put("quantity", i.quantity); put("unitPriceCents", i.unitPriceCents)
                    i.discountPct?.let { put("discountPct", it) }; i.taxPct?.let { put("taxPct", it) }; i.productId?.let { put("productId", it) }
                })
            }
        })
        put("sections", buildJsonArray { d.sections.filter { it.heading.isNotBlank() && it.body.isNotBlank() }.forEach { s -> add(buildJsonObject { put("heading", s.heading); put("body", s.body) }) } })
        fun opt(k: String, v: String?) { if (!v.isNullOrBlank()) put(k, v) else if (!creating) put(k, JsonNull) }
        if (!d.notes.isNullOrBlank()) put("notes", d.notes)
        if (!d.terms.isNullOrBlank()) put("terms", d.terms)
        if (!d.validUntil.isNullOrBlank()) put("validUntil", d.validUntil)
        if (!d.dueDate.isNullOrBlank()) put("dueDate", d.dueDate)
        when {
            d.contactId != null -> put("contactId", d.contactId)
            d.manualContact != null -> put("manualContact", buildJsonObject {
                put("name", d.manualContact!!.name)
                d.manualContact!!.company?.takeIf { it.isNotBlank() }?.let { put("company", it) }
                d.manualContact!!.email?.takeIf { it.isNotBlank() }?.let { put("email", it) }
                d.manualContact!!.phone?.takeIf { it.isNotBlank() }?.let { put("phone", it) }
            })
        }
        opt("templateId", d.templateId); opt("businessProfileId", d.businessProfileId)
        d.dealId?.let { put("dealId", it) }
        // The addressee ("Bill to"); on an edit, null clears a previous one.
        val b = d.billTo
        if (b != null) put("billTo", buildJsonObject {
            put("name", b.name)
            b.company?.takeIf { it.isNotBlank() }?.let { put("company", it) }; b.email?.takeIf { it.isNotBlank() }?.let { put("email", it) }
            b.phone?.takeIf { it.isNotBlank() }?.let { put("phone", it) }; b.address?.takeIf { it.isNotBlank() }?.let { put("address", it) }
            b.contactId?.let { put("contactId", it) }
        }) else if (!creating) put("billTo", JsonNull)
    }.toString()

    private fun doc(o: JsonObject): Document {
        val sd = o["structuredData"].obj
        val contact = o["contact"] as? JsonObject
        val manual = (sd["manualContact"] as? JsonObject)?.let { m -> m.str("name")?.let { ManualContact(it, m.str("company"), m.str("email"), m.str("phone")) } }
        val billTo = (sd["billTo"] as? JsonObject)?.let { b -> b.str("name")?.let { app.zuri.android.domain.documents.BillTo(it, b.str("company"), b.str("email"), b.str("phone"), b.str("address"), b.str("contactId")) } }
        return Document(
            id = o.str("id")!!, type = DocType.of(o.str("documentType")), number = o.str("documentNumber"), title = o.str("title") ?: "",
            status = DocStatus.of(o.str("status")), version = o.int("version") ?: 1, currency = o.str("currency") ?: "ZMW",
            subtotalCents = o.long("subtotalCents") ?: 0, discountCents = o.long("discountCents") ?: 0, taxCents = o.long("taxCents") ?: 0, totalCents = o.long("totalCents") ?: 0,
            items = sd["items"].arr.mapNotNull { i ->
                val io = i.obj
                io.str("description")?.let { LineItem(it, io.double("quantity") ?: 1.0, io.long("unitPriceCents") ?: 0, io.double("discountPct"), io.double("taxPct"), io.str("productId")) }
            },
            sections = sd["sections"].arr.mapNotNull { s -> s.obj.let { so -> so.str("heading")?.let { Section(it, so.str("body") ?: "") } } },
            notes = sd.str("notes"), terms = sd.str("terms"), validUntil = sd.str("validUntil"), dueDate = sd.str("dueDate"),
            contactId = o.str("contactId"), contactName = contact?.str("name"), manualContact = manual, billTo = billTo,
            hasPdf = o.bool("hasPdf") ?: false, shareToken = o.str("shareToken"), aiGenerated = o.bool("aiGenerated") ?: false, aiSummary = o.str("aiSummary"),
            templateId = o.str("templateId"), businessProfileId = o.str("businessProfileId"), sourceDocumentId = o.str("sourceDocumentId"),
            createdAt = o.str("createdAt"), sentAt = o.str("sentAt"), viewedAt = o.str("viewedAt"), paidAt = o.str("paidAt"),
        )
    }
}

private val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
private val JsonElement?.arr: JsonArray get() = this as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.p(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }
private fun JsonObject.str(k: String): String? = p(k)?.contentOrNull?.takeIf { it.isNotEmpty() }
private fun JsonObject.double(k: String): Double? = p(k)?.contentOrNull?.toDoubleOrNull()
private fun JsonObject.long(k: String): Long? = double(k)?.let { kotlin.math.round(it).toLong() }
private fun JsonObject.int(k: String): Int? = double(k)?.toInt()
private fun JsonObject.bool(k: String): Boolean? = p(k)?.contentOrNull?.toBooleanStrictOrNull()
