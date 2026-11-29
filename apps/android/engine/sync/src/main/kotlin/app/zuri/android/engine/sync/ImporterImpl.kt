package app.zuri.android.engine.sync

import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.imports.ImportDone
import app.zuri.android.domain.imports.ImportKind
import app.zuri.android.domain.imports.ImportPlan
import app.zuri.android.domain.imports.Importer
import app.zuri.android.domain.imports.Parsed
import app.zuri.android.domain.imports.PastImport
import app.zuri.android.domain.imports.RowPlan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** /api/import: the server matches rows to existing records (fills only empty fields) and can undo. */
class ImporterImpl(private val api: CloudApi) : Importer {
    private fun body(p: Parsed, source: String?) = buildJsonObject {
        source?.let { put("sourceName", it) }
        p.rows.forEach { (kind, rows) ->
            put(kind.key, buildJsonArray {
                rows.forEach { r -> add(buildJsonObject { r.forEach { (k, v) -> put(k, if (k == "stage") stage(v) else v) } }) }
            })
        }
    }.toString()

    /** The phone's sample says won/lost; the server wants closed_won/closed_lost. */
    private fun stage(v: String) = when (v.trim().lowercase()) { "won" -> "closed_won"; "lost" -> "closed_lost"; else -> v }

    private fun err(e: Throwable) = IllegalStateException(
        (e as? CloudApi.HttpError)?.let { h -> runCatching { (CloudApi.JSON.parseToJsonElement(h.body) as JsonObject).s("error") }.getOrNull() ?: "Zuri cloud answered ${h.code}" }
            ?: "Couldn't reach Zuri cloud",
    )

    override suspend fun preview(p: Parsed, source: String?): Result<ImportPlan> = runCatching {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/import/preview", body(p, source))) as JsonObject
        ImportPlan((r["rows"] as? JsonArray).orEmpty().mapNotNull { x ->
            val o = x as? JsonObject ?: return@mapNotNull null
            val kind = ImportKind.of(o.s("kind") ?: "") ?: return@mapNotNull null
            RowPlan(kind, o.s("index")?.toDoubleOrNull()?.toInt() ?: 0, o.s("action") ?: "error", o.s("reason"))
        })
    }.recoverCatching { throw err(it) }

    override suspend fun commit(p: Parsed, source: String?): Result<ImportDone> = runCatching {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/import/commit", body(p, source))) as JsonObject
        ImportDone(
            r.s("importId") ?: "", count(r["created"]), count(r["updated"]),
            (r["errors"] as? JsonArray).orEmpty().mapNotNull { x -> (x as? JsonObject)?.let { "${it.s("kind")} row ${(it.s("index")?.toDoubleOrNull()?.toInt() ?: 0) + 1}: ${it.s("reason")}" } },
        )
    }.recoverCatching { throw err(it) }

    /** created/updated may be a number or a per-kind map; either way, a total. */
    private fun count(e: JsonElement?): Int = when (e) {
        is JsonPrimitive -> e.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
        is JsonObject -> e.values.sumOf { count(it) }
        is JsonArray -> e.size
        else -> 0
    }

    override suspend fun undo(id: String): Result<String> = runCatching {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/import/$id/undo", "{}")) as JsonObject
        "Removed ${count(r["removed"])}, restored ${count(r["restored"])}" + count(r["kept"]).let { if (it > 0) ", kept $it already in use" else "" }
    }.recoverCatching { e -> if ((e as? CloudApi.HttpError)?.code == 409) throw IllegalStateException("Already undone") else throw err(e) }

    override suspend fun history(): List<PastImport> = runCatching {
        ((CloudApi.JSON.parseToJsonElement(api.getRaw("/api/import/runs").toString()) as JsonObject)["runs"] as? JsonArray).orEmpty().mapNotNull { x ->
            val o = x as? JsonObject ?: return@mapNotNull null
            val sum = (o["summary"] as? JsonObject)?.entries?.joinToString(" · ") { (k, v) ->
                val c = (v as? JsonObject)?.let { (it.s("create")?.toDoubleOrNull()?.toInt() ?: 0) + (it.s("update")?.toDoubleOrNull()?.toInt() ?: 0) } ?: count(v)
                "$c $k"
            }.orEmpty()
            PastImport(o.s("id") ?: return@mapNotNull null, o.s("sourceName"), o.s("createdAt"), o.s("undoneAt") != null || o.s("status") == "undone", sum)
        }
    }.getOrDefault(emptyList())

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
