package app.zuri.android.domain.cloud

import kotlinx.coroutines.flow.StateFlow

/**
 * The owner's WhatsApp, linked as a companion device on their Zuri server. The session lives on the
 * server; this phone asks for a pairing code, watches the state and asks for a reconnect.
 */
enum class LinkState {
    /** Nothing is running. [WhatsAppStatus.everLinked] says whether there's a session to bring back. */
    OFF,
    /** The server is opening the session. */
    CONNECTING,
    /** A pairing code is waiting to be typed into WhatsApp. */
    CODE,
    /** The server is waiting for a scan: it has no saved session, so this phone needs a code. */
    SCAN,
    CONNECTED,
    /** Linked, but the live connection dropped and is being restored. */
    RECONNECTING,
    /** Removed from WhatsApp's linked devices. */
    LOGGED_OUT,
    ERROR,
}

data class WhatsAppStatus(
    val state: LinkState,
    val phone: String? = null,
    val code: String? = null,
    val codeExpiresAtMillis: Long? = null,
    val lastConnectedAtMillis: Long? = null,
    /** The owner disconnected from this phone, so a quiet link isn't a fault. */
    val pausedByOwner: Boolean = false,
) {
    val everLinked: Boolean get() = lastConnectedAtMillis != null

    /** True when a link that used to work isn't working now, so the app should say so. */
    val dropped: Boolean
        get() = everLinked && !pausedByOwner && state in setOf(LinkState.OFF, LinkState.RECONNECTING, LinkState.LOGGED_OUT, LinkState.ERROR, LinkState.SCAN)
}

sealed interface WhatsAppResult {
    data object Done : WhatsAppResult
    data object NotSignedIn : WhatsAppResult
    /** The server doesn't have this call yet: it needs the latest deploy. */
    data object ServerOutOfDate : WhatsAppResult
    /** [message] is the server's own words, or null when it couldn't be reached. */
    data class Failed(val message: String?) : WhatsAppResult
}

interface WhatsAppLink {
    /** The last known state; null until the first successful [refresh]. */
    val status: StateFlow<WhatsAppStatus?>
    suspend fun refresh(): WhatsAppResult
    /** Starts a fresh link for [phoneNumber] (digits with country code). Replaces any saved session. */
    suspend fun requestCode(phoneNumber: String): WhatsAppResult
    /** Brings the saved session back without pairing again. */
    suspend fun reconnect(): WhatsAppResult
    suspend fun disconnect(): WhatsAppResult
}
