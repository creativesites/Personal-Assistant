package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.Problem
import app.zuri.android.domain.cloud.Notice
import app.zuri.android.domain.cloud.Nudge
import app.zuri.android.domain.cloud.Relations
import app.zuri.android.domain.cloud.Standing
import app.zuri.android.domain.cloud.Trend
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The server's proactive, relationships and notifications routes. */
class RelationsImpl(private val api: CloudApi, private val account: CloudAccountStore) : Relations {
    override suspend fun nudges() = load("nudges") { parseNudges(api.getRaw("/api/proactive")) }

    override suspend fun send(nudgeId: String) = act("nudge_send") { api.sendRaw("POST", "/api/proactive/$nudgeId/send", "{}") }

    override suspend fun dismiss(nudgeId: String) = act("nudge_dismiss") { api.sendRaw("PATCH", "/api/proactive/$nudgeId", """{"status":"dismissed"}""") }

    override suspend fun rewrite(nudgeId: String, instruction: String?) = act("nudge_rewrite") {
        val body = JsonObject(if (instruction.isNullOrBlank()) emptyMap() else mapOf("instruction" to JsonPrimitive(instruction.take(500))))
        api.sendRaw("POST", "/api/proactive/$nudgeId/regenerate", body.toString())
    }

    override suspend fun standings() = load("standings") { parseStandings(api.getRaw("/api/relationships")) }

    override suspend fun notices() = load("notices") { parseNotices(api.getRaw("/api/notifications")) }

    override suspend fun markRead(id: String?) = act("notice_read") {
        api.sendRaw("PATCH", if (id == null) "/api/notifications/read-all" else "/api/notifications/$id/read", "{}")
    }

    private suspend fun <T> load(what: String, block: suspend () -> T): Loaded<T> {
        if (account.token == null) return Loaded.NotConnected
        return try {
            Loaded.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApi.SignedOut) {
            Loaded.NotConnected
        } catch (e: Exception) {
            ZuriLog.w("RELATIONS", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            Loaded.Failed(explain(e))
        }
    }

    private suspend fun act(what: String, block: suspend () -> Unit): Problem {
        if (account.token == null) return "Connect Zuri cloud first"
        return try {
            block(); null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ZuriLog.w("RELATIONS", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            explain(e)
        }
    }

    /** The server's own words when it gave some (a plan limit, a missing draft). */
    private fun explain(e: Exception): String = when (e) {
        is CloudApi.HttpError -> serverMessage(e.body) ?: "Zuri cloud answered ${e.code}"
        is CloudApi.SignedOut -> "Your Zuri session has ended. Sign in again."
        is IOException -> "Couldn't reach Zuri cloud"
        else -> "That didn't work"
    }
}

private val JsonElement?.rows: List<JsonObject> get() = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.millis(k: String): Long? = text(k)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

internal fun parseNudges(json: JsonElement): List<Nudge> = (json as JsonObject)["suggestions"].rows.mapNotNull { o ->
    val contact = o["contact"] as? JsonObject
    Nudge(
        id = o.text("id") ?: return@mapNotNull null, type = o.text("suggestionType").orEmpty(), title = o.text("title").orEmpty(),
        body = o.text("body"), draft = o.text("draftMessage"), contactId = contact?.text("id"), name = contact?.text("name") ?: "Someone",
    )
}

internal fun parseStandings(json: JsonElement): List<Standing> = (json as JsonObject)["relationships"].rows.mapNotNull { o ->
    Standing(
        contactId = o.text("id") ?: return@mapNotNull null, name = o.text("name") ?: "Someone",
        // No score means the server hasn't judged them yet: leave them out rather than guess.
        score = o.text("healthScore")?.toDoubleOrNull()?.toInt() ?: return@mapNotNull null,
        trend = when (o.text("healthTrend")) { "improving" -> Trend.IMPROVING; "declining" -> Trend.DECLINING; else -> Trend.STABLE },
        reason = o.text("changeReason"), lastAtMillis = o.millis("lastInteractionAt"),
    )
}

internal fun parseNotices(json: JsonElement): List<Notice> = (json as JsonObject)["notifications"].rows.mapNotNull { o ->
    Notice(
        id = o.text("id") ?: return@mapNotNull null, type = o.text("type").orEmpty(), title = o.text("title").orEmpty(), body = o.text("body").orEmpty(),
        read = o.text("read") == "true", atMillis = o.millis("createdAt"), contactName = (o["contact"] as? JsonObject)?.text("name"),
    )
}
