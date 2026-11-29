package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.local.db.CloudCacheDao
import app.zuri.android.data.local.db.CloudCacheEntity
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.business.AiValue
import app.zuri.android.domain.business.AtRisk
import app.zuri.android.domain.business.BusinessIntelligence
import app.zuri.android.domain.business.ConversationStats
import app.zuri.android.domain.business.FunnelStage
import app.zuri.android.domain.business.HealthPart
import app.zuri.android.domain.business.HealthRollup
import app.zuri.android.domain.business.Insights
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.MonthRevenue
import app.zuri.android.domain.business.Revenue
import app.zuri.android.domain.business.Segments
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * M12 from /api/analytics, using only the honest parts (see the M12 audit in the progress log):
 * /health-rollup (nulls when no data), /revenue (real cents), /funnel, /customers, /predictions,
 * /conversations, /roi. Known stand-ins (health 50 when unknown, 999 days, lead-score "values")
 * are turned into nulls or not read at all.
 */
class IntelligenceImpl(private val api: CloudApi, private val account: CloudAccountStore, private val cache: CloudCacheDao) : BusinessIntelligence {

    override suspend fun insights(): Loaded<Insights> {
        if (account.token == null) return Loaded.NotConnected
        var cachedAt: Long? = null
        var anyOnline = false
        suspend fun read(path: String): JsonElement? = try {
            api.getRaw(path).also { anyOnline = true; cache.put(CloudCacheEntity("bi:$path", it.toString(), System.currentTimeMillis())) }
        } catch (e: Exception) {
            ZuriLog.w("BI", "read_failed", "path" to path, "detail" to (e.message ?: "").take(80))
            if (e is CloudApi.HttpError) null
            else cache.get("bi:$path")?.let { c -> cachedAt = minOf(cachedAt ?: Long.MAX_VALUE, c.savedAt); CloudApi.JSON.parseToJsonElement(c.json) }
        }
        return coroutineScope {
            val h = async { read("/api/analytics/health-rollup") }
            val r = async { read("/api/analytics/revenue") }
            val f = async { read("/api/analytics/funnel") }
            val c = async { read("/api/analytics/customers") }
            val p = async { read("/api/analytics/predictions") }
            val v = async { read("/api/analytics/conversations") }
            val a = async { read("/api/analytics/roi") }
            val insights = Insights(
                health = h.await()?.let(::health), revenue = r.await()?.let(::revenue), funnel = f.await()?.let(::funnel),
                segments = c.await()?.let(::segments), atRisk = p.await()?.let(::atRisk), conversations = v.await()?.let(::conversations),
                ai = a.await()?.let(::ai), cachedAt = cachedAt.takeIf { !anyOnline || it != null },
            )
            if (listOf(insights.health, insights.revenue, insights.funnel, insights.segments, insights.atRisk, insights.conversations, insights.ai).all { it == null })
                Loaded.Failed("Couldn't load your business numbers")
            else Loaded.Ok(insights, insights.cachedAt)
        }
    }

    private fun health(e: JsonElement): HealthRollup {
        val b = e.obj["business"].obj
        val labels = listOf("sales" to "Sales", "pipeline" to "Pipeline", "relationships" to "Relationships", "customerSatisfaction" to "Customer satisfaction", "automation" to "Automation", "knowledge" to "Knowledge")
        return HealthRollup(b.i("overall"), labels.map { (k, l) -> HealthPart(l, b.i(k)) })
    }

    private fun revenue(e: JsonElement): Revenue {
        val o = e.obj
        return Revenue(o.l("total_attributed_cents") ?: 0, o.i("deal_count") ?: 0, o.l("avg_deal_cents"),
            o["by_month"].arr.map { m -> m.obj.let { MonthRevenue(it.s("month") ?: "", it.l("amount_cents") ?: 0, it.i("count") ?: 0) } })
    }

    private fun funnel(e: JsonElement): List<FunnelStage> = e.arr.map { s ->
        val o = s.obj
        FunnelStage(o.s("stage") ?: "", o.i("count") ?: 0, o.d("avg_days_in_stage"), o.d("conversion_rate_to_next"))
    }

    private fun segments(e: JsonElement): Segments {
        val s = e.obj["segments"].obj
        return Segments(s.i("vip") ?: 0, s.i("active") ?: 0, s.i("at_risk") ?: 0, s.i("dormant") ?: 0, s.i("new") ?: 0)
    }

    /** Churn risk with the server's stand-ins removed: 999 days means "never", health 50 may be "unknown". */
    private fun atRisk(e: JsonElement): List<AtRisk> = e.obj["churnRisk"].arr.mapNotNull { x ->
        val o = x.obj
        val id = o.s("contactId") ?: o.s("id") ?: return@mapNotNull null
        AtRisk(id, o.s("name") ?: "", o.i("healthScore"), o.i("daysSinceContact")?.takeIf { it < 999 }, o.s("riskLevel") ?: "medium")
    }

    private fun conversations(e: JsonElement): ConversationStats {
        val o = e.obj
        val sent = o["sentiment"].obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()?.let { k to it } }.toMap()
        return ConversationStats(
            o.i("totalConversations") ?: 0, o.i("todayConversations") ?: 0, o.i("thisWeekConversations") ?: 0, o.d("avgPerDay"),
            sent, o.i("requiresResponseCount") ?: 0, o.d("aiAssistanceRate"),
            o["topTopics"].arr.mapNotNull { t -> t.obj.let { it.s("topic")?.let { name -> name to (it.i("count") ?: 0) } } },
            o["dailyVolume"].arr.mapNotNull { d -> d.obj.let { it.s("date")?.let { day -> day to (it.i("count") ?: 0) } } },
        )
    }

    private fun ai(e: JsonElement): AiValue {
        val o = e.obj
        return AiValue(o.i("aiRepliesSent") ?: 0, o.i("aiRepliesDelta") ?: 0, o.d("hoursSaved") ?: 0.0, o.i("leadsFound") ?: 0, o.i("followUpsAutomated") ?: 0)
    }
}

private val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
private val JsonElement?.arr: JsonArray get() = this as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.d(k: String): Double? = s(k)?.toDoubleOrNull()
private fun JsonObject.i(k: String): Int? = d(k)?.toInt()
private fun JsonObject.l(k: String): Long? = d(k)?.let { kotlin.math.round(it).toLong() }
