package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.local.db.CloudCacheDao
import app.zuri.android.data.local.db.CloudCacheEntity
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.business.BriefItem
import app.zuri.android.domain.business.BusinessAi
import app.zuri.android.domain.business.BusinessAnswer
import app.zuri.android.domain.business.BusinessBrief
import app.zuri.android.domain.business.ContactDetail
import app.zuri.android.domain.business.Deal
import app.zuri.android.domain.business.DealStage
import app.zuri.android.domain.business.FoundRecord
import app.zuri.android.domain.business.Likelihood
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.NextMove
import app.zuri.android.domain.cloud.CloudAdvisor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class BusinessAiImpl(
    private val api: CloudApi, private val account: CloudAccountStore, private val advisor: CloudAdvisor,
    private val cache: CloudCacheDao, private val now: () -> Long = System::currentTimeMillis,
) : BusinessAi {

    override suspend fun brief(): Loaded<BusinessBrief> {
        if (account.token == null) return Loaded.NotConnected
        return try {
            val r = api.getRaw("/api/proactive/brief").obj
            val risk = r["revenueAtRisk"] as? JsonObject
            Loaded.Ok(BusinessBrief(
                r["items"].arr.map { i ->
                    val o = i.obj; val c = o["contact"] as? JsonObject
                    BriefItem(o.s("id") ?: "", o.s("sourceType") ?: "", o.s("headline") ?: "", o.s("detail"), o.d("amountCents")?.toLong(), c?.s("id"), c?.s("name"))
                },
                risk?.d("contactCount")?.toInt() ?: 0, risk?.d("cents")?.toLong() ?: 0,
            ))
        } catch (e: CloudApi.HttpError) {
            // 402 = the plan doesn't include automation: no brief, not an error worth shouting about.
            if (e.code == 402) Loaded.Ok(BusinessBrief(emptyList(), 0, 0)) else Loaded.Failed("Zuri cloud answered ${e.code}")
        } catch (e: Exception) { Loaded.Failed("Couldn't reach Zuri cloud") }
    }

    override suspend fun likelihood(contactId: String): Likelihood? = runCatching {
        val p = api.getRaw("/api/predictions/purchase_likelihood/$contactId").obj["prediction"].obj
        val raw = p.d("predictedValue") ?: p.d("predicted_value") ?: return null
        val pct = if (raw <= 1.0) (raw * 100).toInt() else raw.toInt()
        val conf = (p.d("confidence"))?.let { if (it <= 1.0) (it * 100).toInt() else it.toInt() }
        val ev = when (val e = p["evidence"]) {
            is JsonArray -> e.mapNotNull { (it as? JsonPrimitive)?.contentOrNull ?: (it as? JsonObject)?.let { o -> o.s("text") ?: o.s("description") } }
            is JsonObject -> e.values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            else -> emptyList()
        }
        Likelihood(pct.coerceIn(0, 100), conf, ev)
    }.getOrNull()

    override suspend fun nextMove(contact: ContactDetail, deals: List<Deal>, fresh: Boolean): Result<NextMove> {
        val key = "ai:nextmove:${contact.id}"
        if (!fresh) cache.get(key)?.takeIf { now() - it.savedAt < CACHE_MS }?.let { return Result.success(parse(it.json, it.savedAt)) }
        val open = deals.filter { it.stage != DealStage.WON && it.stage != DealStage.LOST }
        val brief = buildString {
            appendLine("You are my sales coach. Give me ONE concrete next move for this person, this week.")
            appendLine("Person: ${contact.name}" + listOfNotNull(contact.jobTitle, contact.company).joinToString(", ", " (", ")").takeIf { contact.company != null || contact.jobTitle != null }.orEmpty())
            contact.stage?.let { appendLine("Pipeline stage: $it") }
            contact.score?.let { appendLine("Lead score: $it/100") }
            contact.health?.let { appendLine("Relationship health: $it/100" + (contact.trend?.let { t -> ", trend $t" } ?: "")) }
            contact.lastMessageAt?.let { appendLine("Last message: $it") }
            contact.summary?.let { appendLine("What we know about them: $it") }
            contact.buying?.let { appendLine("How they buy: $it") }
            contact.painPoints?.let { appendLine("What they need: $it") }
            if (contact.products.isNotEmpty()) appendLine("Products involved: ${contact.products.joinToString()}")
            open.forEach { d -> appendLine("Open deal: ${d.title}, stage ${d.stage.wire}, value ${d.valueCents?.let { it / 100 } ?: "?"} ${d.currency}" + (d.expectedClose?.let { ", close by $it" } ?: "")) }
            contact.notes?.let { appendLine("My notes: $it") }
            appendLine()
            appendLine("Use what you know from our WhatsApp history too. Reply in exactly three lines, no markdown:")
            appendLine("MOVE: the single action, under 15 words")
            appendLine("WHY: one sentence grounded in the facts above")
            appendLine("MESSAGE: the WhatsApp message I should send, in my usual voice")
        }
        val answer = advisor.ask(brief, business = true) ?: return Result.failure(IllegalStateException("Couldn't reach Zuri cloud"))
        cache.put(CloudCacheEntity(key, answer, now()))
        return Result.success(parse(answer, now()))
    }

    private fun parse(text: String, at: Long) = parseNextMove(text, at)

    override suspend fun find(question: String): Result<BusinessAnswer> = try {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/search/ask", buildJsonObject { put("question", question.trim()) }.toString())).obj
        val kind = r.s("entityType") ?: ""
        Result.success(BusinessAnswer(
            r["results"].arr.take(30).mapNotNull { row ->
                val o = row.obj
                val id = o.s("id") ?: return@mapNotNull null
                val title = o.s("name") ?: o.s("display_name") ?: o.s("title") ?: o.s("company") ?: o.s("document_number") ?: id
                val sub = listOfNotNull(o.s("company").takeIf { it != title }, o.s("status"), o.s("pipeline_stage"), o.s("document_type"), o.s("category")).joinToString(" · ").ifBlank { null }
                FoundRecord(id, kind, title, sub)
            },
            r.s("message"),
        ))
    } catch (e: CloudApi.HttpError) { Result.failure(IllegalStateException("Zuri cloud answered ${e.code}")) } catch (e: Exception) { Result.failure(IllegalStateException("Couldn't reach Zuri cloud")) }

    override suspend fun advise(question: String, context: String?): Result<String> {
        val q = if (context.isNullOrBlank()) question else "Context (what I'm looking at in my Zuri business studio):\n$context\n\nMy question: $question"
        return advisor.ask(q, business = true)?.let { Result.success(it.replace("**", "").replace(Regex("\\[ACTION:[^\\]]*\\]"), "").trim()) }
            ?: Result.failure<String>(IllegalStateException("Couldn't reach Zuri cloud")).also { ZuriLog.w("STUDIO", "advise_failed") }
    }

    private companion object { const val CACHE_MS = 6 * 60 * 60 * 1000L }
}


/** Splits the coach's MOVE/WHY/MESSAGE reply; anything else is shown whole as the move. */
internal fun parseNextMove(text: String, at: Long): NextMove {
    val clean = text.replace("**", "").replace(Regex("\\[ACTION:[^\\]]*\\]"), "")
    fun field(name: String) = Regex("(?im)^\\s*$name\\s*:\\s*(.+?)(?=^\\s*(MOVE|WHY|MESSAGE)\\s*:|\\z)", setOf(RegexOption.DOT_MATCHES_ALL)).find(clean)?.groupValues?.get(1)?.trim()?.trim('"', '“', '”')
    val move = field("MOVE")
    return if (move != null) NextMove(move, field("WHY"), field("MESSAGE"), at) else NextMove(clean.trim().take(400), null, null, at)
}

private val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
private val JsonElement?.arr: JsonArray get() = this as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.d(k: String): Double? = s(k)?.toDoubleOrNull()
