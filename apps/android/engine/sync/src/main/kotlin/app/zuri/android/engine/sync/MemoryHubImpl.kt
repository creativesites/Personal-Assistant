package app.zuri.android.engine.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.local.db.ZuriDatabase
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.memory.HubMemory
import app.zuri.android.domain.memory.KindAccuracy
import app.zuri.android.domain.memory.MemoryAction
import app.zuri.android.domain.memory.MemoryHub
import app.zuri.android.domain.memory.NeedsPerson
import app.zuri.android.domain.memory.PersonMemories
import app.zuri.android.domain.memory.RejectReason
import app.zuri.android.domain.memory.Taught
import app.zuri.android.domain.memory.Upcoming
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** The memory hub on the phone (docs/MEMORY_API.md). */
class MemoryHubImpl(
    private val context: Context, private val api: CloudApi, private val account: CloudAccountStore,
    private val db: ZuriDatabase, private val prefs: SyncPrefs,
) : MemoryHub {

    private suspend fun <T> load(what: String, block: suspend () -> T): Loaded<T> {
        if (account.token == null) return Loaded.NotConnected
        return try { Loaded.Ok(block()) } catch (e: CloudApi.SignedOut) { Loaded.NotConnected } catch (e: Exception) {
            ZuriLog.w("MEMORY", "${what}_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(160))
            Loaded.Failed(if (e is CloudApi.HttpError) "Zuri cloud answered ${e.code}" else "Couldn't reach Zuri cloud")
        }
    }

    private suspend fun ok(what: String, block: suspend () -> Unit) =
        account.token != null && runCatching { block() }.onFailure { ZuriLog.w("MEMORY", "${what}_failed", "detail" to (it.message ?: "").take(160)) }.isSuccess

    override suspend fun cloudSync(): Boolean? = if (account.token == null) null else runCatching { api.getRaw("/api/memory/settings").obj.b("cloudSync") ?: false }.getOrNull()

    override suspend fun setCloudSync(on: Boolean, purge: Boolean) = ok("settings") {
        api.sendRaw("PUT", "/api/memory/settings", buildJsonObject { put("cloudSync", on); if (!on) put("purge", purge) }.toString())
        if (on) prefs.setMemoryUploadedUntil(0L)
    }

    override suspend fun feed(source: String?) = load("feed") {
        api.getRaw("/api/memory/feed", buildMap { put("limit", "80"); source?.let { put("source", it) } }).obj["memories"].arr.map { mem(it.obj) }
    }

    override suspend fun person(contactId: String) = load("person") {
        val r = api.getRaw("/api/memory/feed", mapOf("contactId" to contactId, "limit" to "80")).obj
        PersonMemories(
            r["memories"].arr.map { mem(it.obj) },
            r["upcoming"].arr.map { e -> e.obj.let { Upcoming(it.s("title") ?: it.s("name") ?: "", it.s("eventDatetime") ?: it.s("startTime") ?: it.s("eventDate") ?: it.s("start")) } },
        )
    }

    override suspend fun accuracy() = runCatching {
        api.getRaw("/api/memory/lessons", mapOf("limit" to "1")).obj["accuracy"].arr.map { a ->
            val o = a.obj
            KindAccuracy(o.s("kind") ?: "", o.i("confirmed") ?: 0, o.i("rejected") ?: 0, o.i("edited") ?: 0, o.d("rate"))
        }
    }.getOrDefault(emptyList())

    private suspend fun feedback(m: HubMemory, action: String, reason: String? = null) = ok("feedback") {
        api.sendRaw("POST", "/api/memory/feedback", buildJsonObject {
            put("source", m.source); put("itemId", m.id); put("action", action); reason?.let { put("reason", it) }
        }.toString())
    }

    override suspend fun confirm(m: HubMemory) = feedback(m, "confirm")
    override suspend fun reject(m: HubMemory, reason: RejectReason) = feedback(m, "reject", reason.wire)
    override suspend fun done(m: HubMemory) = feedback(m, "done")
    override suspend fun forget(m: HubMemory) = ok("forget") { api.sendRaw("DELETE", "/api/memory/${m.source}/${m.id}", null) }

    override suspend fun act(m: HubMemory, action: MemoryAction, dueAtIso: String?, remindAtIso: String?, hasTime: Boolean): Result<HubMemory> = try {
        val body = buildJsonObject {
            put("type", action.wire); dueAtIso?.let { put("dueAt", it); put("dueHasTime", hasTime) }; remindAtIso?.let { put("remindAt", it) }
        }.toString()
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/memory/${m.source}/${m.id}/actions", body)).obj
        Result.success(mem(r["item"].obj, source = "item"))
    } catch (e: CloudApi.HttpError) {
        val why = runCatching { CloudApi.JSON.parseToJsonElement(e.body).obj.s("error") }.getOrNull()
        Result.failure(IllegalStateException(when (why) { "due_required" -> "Pick a date first"; "contact_required" -> "This memory isn't linked to a person"; else -> why ?: "Zuri cloud answered ${e.code}" }))
    } catch (e: Exception) { Result.failure(IllegalStateException("Couldn't reach Zuri cloud")) }

    override suspend fun linkDeviceEvent(itemId: String, ref: String) = ok("calendar_ref") {
        api.sendRaw("PATCH", "/api/memory/item/$itemId", buildJsonObject { put("deviceCalendarRef", ref) }.toString())
    }

    override suspend fun teach(text: String): Result<Taught> = try {
        val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/memory/teach", buildJsonObject {
            put("text", text.trim()); put("tz", java.util.TimeZone.getDefault().id)
        }.toString())).obj
        Result.success(Taught(
            r["items"].arr.map { mem(it.obj, source = "item") },
            r["needsPerson"].arr.map { n ->
                val o = n.obj
                NeedsPerson(o.s("itemId") ?: "", o.s("personName") ?: "", o["candidates"].arr.mapNotNull { c -> c.obj.let { co -> co.s("contactId")?.let { it to (co.s("name") ?: it) } } })
            },
        ))
    } catch (e: CloudApi.HttpError) { Result.failure(IllegalStateException("Zuri cloud answered ${e.code}")) } catch (e: Exception) { Result.failure(IllegalStateException("Couldn't reach Zuri cloud")) }

    override suspend fun setPerson(itemId: String, contactId: String) = ok("set_person") {
        api.sendRaw("PATCH", "/api/memory/item/$itemId", buildJsonObject { put("contactId", contactId) }.toString())
    }

    override suspend fun localChat(serverConversationId: String): String? = db.cloudSyncDao().conversationByRemote(serverConversationId)?.id

    override suspend fun upload(): Int {
        if (account.token == null || cloudSync() != true) return 0
        val since = prefs.memoryUploadedUntil()
        val all = db.cloudSyncDao().memoriesChangedSince(since, 200)
        if (all.isEmpty()) return 0
        // The server rejects a whole batch for one bad row: never send an empty text.
        val rows = all.filter { it.item.text.isNotBlank() }
        if (rows.isEmpty()) { prefs.setMemoryUploadedUntil(all.maxOf { it.item.updatedAt }); return 0 }
        val body = buildJsonObject {
            put("deviceId", account.deviceId)
            put("items", buildJsonArray {
                rows.forEach { r ->
                    val m = r.item
                    add(buildJsonObject {
                        put("id", m.id); put("origin", if (m.origin == "RULES") "device_rules" else "device_model"); put("kind", m.kind.lowercase()); put("text", m.text)
                        r.remoteConversationId?.let { put("conversationId", it) }; r.waMessageId?.let { put("sourceWaMessageId", it) }
                        put("sourceQuote", m.sourceQuote); put("sourceSentAt", Instant.ofEpochMilli(m.sourceSentAt).toString())
                        m.dueAt?.let { put("dueAt", Instant.ofEpochMilli(it).toString()) }; m.dueText?.let { put("dueText", it) }; put("dueHasTime", m.dueHasTime)
                        put("confidence", m.confidence.toDouble()); put("status", m.status.lowercase()); put("review", m.review.lowercase()); put("pinned", false)
                        put("updatedAt", Instant.ofEpochMilli(m.updatedAt).toString())
                    })
                }
            })
            put("deleted", buildJsonArray { })
        }.toString()
        return try {
            api.sendRaw("POST", "/api/memory/items:batch", body)
            prefs.setMemoryUploadedUntil(all.maxOf { it.item.updatedAt })
            ZuriLog.i("MEMORY", "uploaded", "n" to rows.size)
            rows.size
        } catch (e: CloudApi.HttpError) {
            // 400 invalid_body names the bad field; log it and move past this batch so one bad row
            // can't stop memory sync for good (the rows stay on the phone either way).
            ZuriLog.w("MEMORY", "upload_rejected", "code" to e.code, "detail" to e.body.take(200))
            if (e.code == 400) prefs.setMemoryUploadedUntil(all.maxOf { it.item.updatedAt })
            0
        } catch (e: Exception) { ZuriLog.w("MEMORY", "upload_failed", "detail" to (e.message ?: "").take(120)); 0 }
    }

    override fun remind(itemId: String, text: String, atMillis: Long) {
        val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0)
        WorkManager.getInstance(context).enqueueUniqueWork(
            "memory-remind-$itemId", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<MemoryReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("text" to text.take(300), "id" to itemId)).build(),
        )
    }

    private fun mem(o: JsonObject, source: String? = null): HubMemory {
        val draft = (o["followupDraft"] as? JsonObject)?.get("messages").arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return HubMemory(
            source = source ?: o.s("source") ?: "item", id = o.s("id") ?: "", kind = o.s("kind") ?: "fact", text = o.s("text") ?: "",
            contactId = o.s("contactId"), contactName = o.s("contactName"), confidence = o.d("confidence"), createdAt = o.s("createdAt"),
            status = o.s("status"), pinned = o.b("pinned") ?: false, dueAt = o.s("dueAt"), review = o.s("review"),
            conversationId = o.s("conversationId"), messageId = o.s("messageId") ?: o.s("sourceMessageId"),
            followup = draft, eventId = o.s("eventId"), deviceCalendarRef = o.s("deviceCalendarRef"),
        )
    }
}

/** Posts a task reminder. The lock screen shows only "Zuri reminder"; the text appears once unlocked. */
class MemoryReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val text = inputData.getString("text") ?: return Result.success()
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return Result.success()
        nm.createNotificationChannel(NotificationChannel("memory_reminders", "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName)
            ?.let { android.app.PendingIntent.getActivity(applicationContext, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE) }
        val public = android.app.Notification.Builder(applicationContext, "memory_reminders").setSmallIcon(applicationContext.applicationInfo.icon).setContentTitle("Zuri reminder").build()
        val n = android.app.Notification.Builder(applicationContext, "memory_reminders").setSmallIcon(applicationContext.applicationInfo.icon)
            .setContentTitle("Reminder").setContentText(text).setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setVisibility(android.app.Notification.VISIBILITY_PRIVATE).setPublicVersion(public).setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify((inputData.getString("id") ?: text).hashCode(), n) }
        return Result.success()
    }
}

private val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
private val JsonElement?.arr: JsonArray get() = this as? JsonArray ?: JsonArray(emptyList())
private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
private fun JsonObject.d(k: String): Double? = s(k)?.toDoubleOrNull()
private fun JsonObject.i(k: String): Int? = d(k)?.toInt()
private fun JsonObject.b(k: String): Boolean? = s(k)?.toBooleanStrictOrNull()
