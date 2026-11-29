package app.zuri.android.domain.business

/**
 * Business intelligence (M12). Rule from the plan: no number without a source, and no made-up
 * zeros. Every figure here comes from a real record (payments, deals, documents, messages); where
 * the server has no data it stays null and the phone shows "—". Each part loads on its own, so one
 * failing source never blanks the rest.
 */
data class HealthPart(val label: String, val score: Int?)
data class HealthRollup(val overall: Int?, val parts: List<HealthPart>)

data class MonthRevenue(val month: String, val cents: Long, val count: Int)
data class Revenue(val totalCents: Long, val deals: Int, val avgDealCents: Long?, val byMonth: List<MonthRevenue>)

data class FunnelStage(val stage: String, val count: Int, val avgDays: Double?, val toNextRate: Double?)

data class Segments(val vip: Int, val active: Int, val atRisk: Int, val dormant: Int, val new: Int)

/** Someone drifting away. [health] and [daysSince] are null when unknown (never a stand-in number). */
data class AtRisk(val contactId: String, val name: String, val health: Int?, val daysSince: Int?, val level: String)

data class ConversationStats(
    val total: Int, val today: Int, val week: Int, val avgPerDay: Double?,
    val sentiment: Map<String, Int>, val needReply: Int, val aiRatePct: Double?,
    val topics: List<Pair<String, Int>>, val daily: List<Pair<String, Int>>,
)

/** AI's work for the owner over 30 days. Hours are an estimate (3 minutes per reply) and labelled so. */
data class AiValue(val replies: Int, val repliesDelta: Int, val hoursEstimate: Double, val leadsFound: Int, val followUps: Int)

data class Insights(
    val health: HealthRollup?, val revenue: Revenue?, val funnel: List<FunnelStage>?, val segments: Segments?,
    val atRisk: List<AtRisk>?, val conversations: ConversationStats?, val ai: AiValue?,
    /** Set when shown from the phone's saved copy (offline). */
    val cachedAt: Long? = null,
)

interface BusinessIntelligence {
    suspend fun insights(): Loaded<Insights>
}
