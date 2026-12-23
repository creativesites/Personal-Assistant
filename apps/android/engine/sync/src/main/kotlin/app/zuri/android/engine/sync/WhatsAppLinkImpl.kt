package app.zuri.android.engine.sync

import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.cloud.CloudSync
import app.zuri.android.domain.cloud.LinkState
import app.zuri.android.domain.cloud.WhatsAppLink
import app.zuri.android.domain.cloud.WhatsAppResult
import app.zuri.android.domain.cloud.WhatsAppStatus
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Talks to the server's /api/whatsapp routes. */
class WhatsAppLinkImpl(
    private val api: CloudApi,
    private val account: CloudAccountStore,
    private val prefs: SyncPrefs,
    private val sync: CloudSync,
) : WhatsAppLink {
    private val _status = MutableStateFlow<WhatsAppStatus?>(null)
    override val status: StateFlow<WhatsAppStatus?> = _status

    override suspend fun refresh(): WhatsAppResult = call {
        val before = _status.value?.state
        val next = parseWhatsAppStatus(api.getRaw("/api/whatsapp/status"))
        if (next.state == LinkState.CONNECTED) prefs.setWhatsAppPaused(false)
        _status.value = next.copy(pausedByOwner = prefs.whatsAppPaused())
        // A link that has just come up has chats to bring over.
        if (next.state == LinkState.CONNECTED && before != null && before != LinkState.CONNECTED) sync.syncNow()
    }

    override suspend fun requestCode(phoneNumber: String): WhatsAppResult = call {
        api.sendRaw("POST", "/api/whatsapp/connect", JsonObject(mapOf("phoneNumber" to JsonPrimitive(phoneNumber))).toString())
        prefs.setWhatsAppPaused(false)
        // Show progress at once, without the old code.
        _status.value = WhatsAppStatus(LinkState.CONNECTING, phone = phoneNumber, lastConnectedAtMillis = _status.value?.lastConnectedAtMillis)
    }

    override suspend fun reconnect(): WhatsAppResult = call(missingRoute = WhatsAppResult.ServerOutOfDate) {
        api.sendRaw("POST", "/api/whatsapp/reconnect", "{}")
        prefs.setWhatsAppPaused(false)
        _status.value = _status.value?.copy(state = LinkState.CONNECTING, pausedByOwner = false)
    }

    override suspend fun disconnect(): WhatsAppResult = call {
        api.sendRaw("DELETE", "/api/whatsapp/connect", null)
        prefs.setWhatsAppPaused(true)
        _status.value = _status.value?.copy(state = LinkState.OFF, code = null, pausedByOwner = true)
    }

    private suspend fun call(missingRoute: WhatsAppResult? = null, block: suspend () -> Unit): WhatsAppResult {
        if (account.token == null) { _status.value = null; return WhatsAppResult.NotSignedIn }
        return try {
            block()
            WhatsAppResult.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApi.SignedOut) {
            WhatsAppResult.NotSignedIn
        } catch (e: CloudApi.HttpError) {
            if (e.code == 404 && missingRoute != null) missingRoute else WhatsAppResult.Failed(serverMessage(e.body))
        } catch (e: IOException) {
            WhatsAppResult.Failed(null)
        } catch (e: Exception) {
            WhatsAppResult.Failed(null)
        }
    }
}

/** The "error" (or "message") field of a server error body. */
internal fun serverMessage(body: String): String? = runCatching {
    val o = Json.parseToJsonElement(body) as JsonObject
    ((o["error"] ?: o["message"]) as? JsonPrimitive)?.contentOrNull
}.getOrNull()?.takeIf { it.isNotBlank() }

/** GET /api/whatsapp/status. */
internal fun parseWhatsAppStatus(json: JsonElement): WhatsAppStatus {
    val o = json as JsonObject
    fun text(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    fun time(key: String) = text(key)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
    val state = when (text("status")) {
        "connected" -> LinkState.CONNECTED
        "connecting" -> LinkState.CONNECTING
        "link_code_pending" -> LinkState.CODE
        "qr_pending" -> LinkState.SCAN
        "reconnecting" -> LinkState.RECONNECTING
        "logged_out" -> LinkState.LOGGED_OUT
        "error" -> LinkState.ERROR
        else -> LinkState.OFF
    }
    val code = text("linkCode").takeIf { state == LinkState.CODE }
    return WhatsAppStatus(
        // A pairing with no code yet is still connecting.
        state = if (state == LinkState.CODE && code == null) LinkState.CONNECTING else state,
        phone = text("phone"), code = code, codeExpiresAtMillis = time("linkCodeExpiresAt"), lastConnectedAtMillis = time("lastConnectedAt"),
    )
}
