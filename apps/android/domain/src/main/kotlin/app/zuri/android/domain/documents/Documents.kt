package app.zuri.android.domain.documents

import kotlin.math.floor

/**
 * Business documents (M11), from the owner's Zuri account (services/api routes/documents.ts).
 * Money is in cents (ngwee). Every figure shown is computed by [DocumentMath], which matches the
 * server's computeTotals to the cent (golden test), or comes from the server itself.
 */
enum class DocType(val wire: String, val label: String, val group: DocGroup) {
    QUOTATION("quotation", "Quotation", DocGroup.QUOTES), INVOICE("invoice", "Invoice", DocGroup.INVOICES),
    RECEIPT("receipt", "Receipt", DocGroup.RECEIPTS), PURCHASE_ORDER("purchase_order", "Purchase order", DocGroup.OTHER),
    DELIVERY_NOTE("delivery_note", "Delivery note", DocGroup.OTHER), CREDIT_NOTE("credit_note", "Credit note", DocGroup.INVOICES),
    DEBIT_NOTE("debit_note", "Debit note", DocGroup.INVOICES), CATALOG("catalog", "Catalog", DocGroup.OTHER),
    PRICE_SHEET("price_sheet", "Price sheet", DocGroup.QUOTES), PROPOSAL("proposal", "Proposal", DocGroup.AGREEMENTS),
    CONTRACT("contract", "Contract", DocGroup.AGREEMENTS), STATEMENT_OF_WORK("statement_of_work", "Statement of work", DocGroup.AGREEMENTS),
    SERVICE_AGREEMENT("service_agreement", "Service agreement", DocGroup.AGREEMENTS), NDA("nda", "NDA", DocGroup.AGREEMENTS),
    MSA("msa", "Master services agreement", DocGroup.AGREEMENTS), ACCOUNT_STATEMENT("account_statement", "Account statement", DocGroup.OTHER),
    EXPENSE_REPORT("expense_report", "Expense report", DocGroup.OTHER), EXPENSE_CLAIM("expense_claim", "Expense claim", DocGroup.OTHER);

    /** What the server converts this into (CONVERSION_MAP), if anything. */
    val convertsTo: DocType? get() = when (this) {
        QUOTATION -> INVOICE; INVOICE -> RECEIPT; PURCHASE_ORDER -> DELIVERY_NOTE; PROPOSAL -> CONTRACT; MSA -> STATEMENT_OF_WORK; else -> null
    }
    /** Documents that are about money and line items (agreements are mostly text sections). */
    val priced: Boolean get() = group != DocGroup.AGREEMENTS && this != NDA

    companion object { fun of(wire: String?) = entries.firstOrNull { it.wire == wire } ?: QUOTATION }
}

enum class DocGroup { QUOTES, INVOICES, RECEIPTS, AGREEMENTS, OTHER }

enum class DocStatus(val wire: String, val label: String) {
    DRAFT("draft", "Draft"), GENERATED("generated", "Ready"), SENT("sent", "Sent"), VIEWED("viewed", "Viewed"),
    ACCEPTED("accepted", "Accepted"), REJECTED("rejected", "Rejected"), PAID("paid", "Paid"), EXPIRED("expired", "Expired"),
    DOWNLOADED("downloaded", "Downloaded"), ARCHIVED("archived", "Archived");
    companion object { fun of(wire: String?) = entries.firstOrNull { it.wire == wire } ?: DRAFT }
}

/** One line, exactly the server's lineItemSchema. [quantity] may be fractional (1.5 hours). */
data class LineItem(
    val description: String, val quantity: Double, val unitPriceCents: Long,
    val discountPct: Double? = null, val taxPct: Double? = null, val productId: String? = null,
)

data class Totals(val lines: List<Long>, val subtotalCents: Long, val discountCents: Long, val taxCents: Long, val totalCents: Long)

/** A port of computeTotals (services/api/src/routes/documents.ts): per-line, percent-only, tax after discount. */
object DocumentMath {
    /** JavaScript's Math.round: halves go up (Kotlin's roundToLong would send them to even). */
    fun jsRound(x: Double): Long = floor(x + 0.5).toLong()

    fun compute(items: List<LineItem>): Totals {
        var sub = 0L; var disc = 0L; var tax = 0L
        val lines = items.map { i ->
            val lineSubtotal = jsRound(i.quantity * i.unitPriceCents)
            val discount = jsRound(lineSubtotal * ((i.discountPct ?: 0.0) / 100))
            val after = lineSubtotal - discount
            val t = jsRound(after * ((i.taxPct ?: 0.0) / 100))
            sub += lineSubtotal; disc += discount; tax += t
            after + t
        }
        return Totals(lines, sub, disc, tax, sub - disc + tax)
    }
}

data class Section(val heading: String, val body: String)
data class ManualContact(val name: String, val company: String? = null, val email: String? = null, val phone: String? = null)

/**
 * Who the document is addressed to ("Bill to"), when that isn't the person it's sent to: a company's
 * accounts office, a parent paying for a child, a manager signing off. Stored in structuredData.billTo.
 */
data class BillTo(val name: String, val company: String? = null, val email: String? = null, val phone: String? = null, val address: String? = null, val contactId: String? = null)

data class Document(
    val id: String, val type: DocType, val number: String?, val title: String, val status: DocStatus, val version: Int,
    val currency: String, val subtotalCents: Long, val discountCents: Long, val taxCents: Long, val totalCents: Long,
    val items: List<LineItem>, val sections: List<Section>, val notes: String?, val terms: String?,
    val validUntil: String?, val dueDate: String?,
    val contactId: String?, val contactName: String?, val manualContact: ManualContact?,
    /** A separate addressee, when set. */
    val billTo: BillTo? = null,
    val hasPdf: Boolean, val shareToken: String?, val aiGenerated: Boolean, val aiSummary: String?,
    val templateId: String?, val businessProfileId: String?, val sourceDocumentId: String?,
    val createdAt: String?, val sentAt: String?, val viewedAt: String?, val paidAt: String?,
) {
    /** The name on the document: the addressee when set, else the person. */
    val clientName: String? get() = billTo?.name ?: contactName ?: manualContact?.name
    /** The person it's linked to and sent to. */
    val recipientName: String? get() = contactName ?: manualContact?.name
    val editable: Boolean get() = status == DocStatus.DRAFT
    /** An invoice someone still owes. */
    val outstanding: Boolean get() = type == DocType.INVOICE && status in setOf(DocStatus.GENERATED, DocStatus.SENT, DocStatus.VIEWED, DocStatus.ACCEPTED, DocStatus.DOWNLOADED)
}

data class DocEvent(val type: String, val at: String?)
data class DocTemplate(val id: String, val name: String, val layoutKey: String?, val system: Boolean)
data class BrandProfile(val id: String, val name: String, val companyName: String?, val isDefault: Boolean, val currency: String?, val taxRate: Double, val terms: String?)
/** One of the owner's companies (brand profiles): what goes on the letterhead and how to pay. */
data class CompanyProfile(
    val id: String? = null, val name: String = "", val companyName: String = "", val tagline: String = "",
    val phone: String = "", val email: String = "", val website: String = "", val address: String = "",
    val taxId: String = "", val registrationNumber: String = "",
    val bankName: String = "", val accountName: String = "", val accountNumber: String = "", val branchCode: String = "",
    val momoProvider: String = "", val momoNumber: String = "",
    val currency: String = "ZMW", val taxRate: Double = 0.0, val terms: String = "", val paymentInstructions: String = "", val footer: String = "",
    val logoUrl: String? = null, val isDefault: Boolean = false,
)

data class QualityReport(val score: Int, val issues: List<String>, val recommendation: String?)

/** What the editor saves: a new draft, or changes to one. */
data class DocDraft(
    val type: DocType, val title: String?, val currency: String, val items: List<LineItem>, val sections: List<Section>,
    val notes: String?, val terms: String?, val validUntil: String?, val dueDate: String?,
    val contactId: String?, val manualContact: ManualContact?, val templateId: String?, val businessProfileId: String?,
    val billTo: BillTo? = null, val dealId: String? = null,
)

sealed interface DocResult {
    data class Ok(val document: Document) : DocResult
    data class Failed(val message: String) : DocResult
}

interface Documents {
    suspend fun list(): app.zuri.android.domain.business.Loaded<List<Document>>
    suspend fun get(id: String): app.zuri.android.domain.business.Loaded<Pair<Document, List<DocEvent>>>
    suspend fun versions(id: String): List<Document>
    suspend fun create(draft: DocDraft): DocResult
    /** Zuri drafts it from one instruction ("10 school uniforms at K250, due Friday"). */
    suspend fun draftWithAi(type: DocType, contactId: String, instruction: String): DocResult
    suspend fun update(id: String, draft: DocDraft): DocResult
    /** Drafts are deleted; anything else is archived. Returns null on success. */
    suspend fun delete(id: String): String?
    suspend fun setStatus(id: String, status: DocStatus): DocResult
    suspend fun convert(id: String): DocResult
    suspend fun revise(id: String): DocResult
    suspend fun duplicate(id: String): DocResult
    /** Renders the PDF on the server (draft → ready). Returns null on success. */
    suspend fun render(id: String): String?
    /** Downloads the rendered PDF into the app's cache and returns its path, rendering first if needed. */
    suspend fun pdf(id: String): Result<String>
    /** Sends the PDF on WhatsApp (renders if needed, marks it sent): to [toContactId] when given, else the linked person. Null on success. */
    suspend fun sendOnWhatsApp(id: String, caption: String?, toContactId: String? = null): String?
    suspend fun chatHistory(id: String): List<Pair<String, String>>
    /** "Add a 10% discount", "change the due date to Friday": Zuri edits the draft and replies. */
    suspend fun chat(id: String, instruction: String): Result<String>
    suspend fun quality(id: String): QualityReport?
    suspend fun templates(): List<DocTemplate>
    suspend fun profiles(): List<BrandProfile>
    suspend fun companies(): List<CompanyProfile> = emptyList()
    /** Creates (no id) or updates a company; returns it as saved. */
    suspend fun saveCompany(c: CompanyProfile): Result<CompanyProfile> = Result.failure(UnsupportedOperationException())
    suspend fun setDefaultCompany(id: String): Boolean = false
    suspend fun deleteCompany(id: String): String? = "Not supported"
    /** Uploads the company's logo (PNG or JPEG bytes). */
    suspend fun uploadLogo(id: String, bytes: ByteArray, mime: String): Boolean = false
    /** The logo image, for showing on the phone. */
    suspend fun logo(id: String): ByteArray? = null
    /** Past addressees first, then matching contacts: for the Bill to picker. */
    suspend fun addressees(query: String): List<BillTo> = emptyList()
    /** The public link a client can open (records views). */
    fun shareLink(token: String): String
}
