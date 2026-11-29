package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.meetings.MeetingAttendee
import app.zuri.android.domain.meetings.MeetingHandoff
import app.zuri.android.domain.meetings.MeetingImport
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Posts MeetingMind payloads to /api/meetings/import and links unmatched attendees. */
class MeetingHandoffImpl(private val api: CloudApi, private val account: CloudAccountStore) : MeetingHandoff {
    override suspend fun import(json: String): Result<MeetingImport> {
        if (account.token == null) return Result.failure(IllegalStateException("Connect Zuri cloud to receive meetings"))
        val payload = runCatching { CloudApi.JSON.parseToJsonElement(json) as JsonObject }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("That isn't a MeetingMind meeting"))
        if (payload.s("schema") != MeetingHandoff.SCHEMA) return Result.failure(IllegalArgumentException("Unsupported meeting format"))
        val meeting = payload["meeting"] as? JsonObject ?: return Result.failure(IllegalArgumentException("The meeting is empty"))
        return try {
            val r = CloudApi.JSON.parseToJsonElement(api.sendRaw("POST", "/api/meetings/import", json)) as JsonObject
            val items = (r["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val notes = items.count { it.s("kind") == "note" }
            ZuriLog.i("MEETINGS", "imported", "items" to items.size)
            Result.success(
                MeetingImport(
                    meetingId = r.s("meetingId") ?: "", created = r.s("created")?.toBooleanStrictOrNull() ?: true, title = meeting.s("title"),
                    actionItems = items.size - notes, decisions = notes,
                    attendees = (r["attendees"] as? JsonArray).orEmpty().mapNotNull { a ->
                        (a as? JsonObject)?.let { o ->
                            MeetingAttendee(
                                o.s("position")?.toDoubleOrNull()?.toInt() ?: 0, o.s("name") ?: "", o.s("isMe")?.toBooleanStrictOrNull() ?: false, o.s("contactId"),
                                (o["candidates"] as? JsonArray).orEmpty().mapNotNull { c ->
                                    (c as? JsonObject)?.let { co -> (co.s("contactId") ?: co.s("id"))?.let { id -> id to (co.s("name") ?: co.s("displayName") ?: id) } }
                                },
                            )
                        }
                    },
                    recapDrafted = r["recap"].let { it != null && it !is JsonNull },
                ),
            )
        } catch (e: CloudApi.HttpError) {
            ZuriLog.w("MEETINGS", "import_failed", "code" to e.code)
            Result.failure(IllegalStateException(if (e.code == 429) "Today's meeting limit is reached; it will go through tomorrow" else "Zuri cloud answered ${e.code}"))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Couldn't reach Zuri cloud"))
        }
    }

    override suspend fun linkAttendee(meetingId: String, position: Int, contactId: String) =
        runCatching { api.sendRaw("PUT", "/api/meetings/$meetingId/attendees/$position", """{"contactId":${JsonPrimitive(contactId)}}""") }.isSuccess

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
