package app.zuri.android.domain.business

/**
 * The business AI layer (M10+): the brief, purchase likelihood, a sales coach's next best move,
 * and plain-language questions about the business. Everything is read from the owner's account
 * and says where it came from; nothing is sent without the owner's tap.
 */
data class BriefItem(val id: String, val kind: String, val headline: String, val detail: String?, val amountCents: Long?, val contactId: String?, val contactName: String?)
data class BusinessBrief(val items: List<BriefItem>, val atRiskPeople: Int, val atRiskCents: Long)

/** How likely this person is to buy soon, 0–100, with the signals behind it. */
data class Likelihood(val percent: Int, val confidence: Int?, val evidence: List<String>)

/** One move to make this week, why, and the message to send (from the coach). */
data class NextMove(val move: String, val why: String?, val message: String?, val savedAt: Long)

data class FoundRecord(val id: String, val kind: String, val title: String, val subtitle: String?)
data class BusinessAnswer(val records: List<FoundRecord>, val note: String?)

interface BusinessAi {
    suspend fun brief(): Loaded<BusinessBrief>
    suspend fun likelihood(contactId: String): Likelihood?
    /** The coach's next move for [contact] (and their open deals); cached for a few hours unless [fresh]. */
    suspend fun nextMove(contact: ContactDetail, deals: List<Deal>, fresh: Boolean = false): Result<NextMove>
    /** Finds records ("customers who owe me", "low stock items") from a plain question. */
    suspend fun find(question: String): Result<BusinessAnswer>
    /** Business advice from the Advisor, with [context] (what's on screen) put in front of the question. */
    suspend fun advise(question: String, context: String? = null): Result<String>
}
