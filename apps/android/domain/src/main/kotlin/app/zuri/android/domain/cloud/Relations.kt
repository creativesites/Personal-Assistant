package app.zuri.android.domain.cloud

import app.zuri.android.domain.business.Loaded
import app.zuri.android.domain.business.Problem

/** A suggestion from the server to get back in touch, with a message ready to send. */
data class Nudge(val id: String, val type: String, val title: String, val body: String?, val draft: String?, val contactId: String?, val name: String)

enum class Trend { IMPROVING, STABLE, DECLINING }

/** How things stand with one person, as the server scores it (0 to 100). */
data class Standing(val contactId: String, val name: String, val score: Int, val trend: Trend, val reason: String?, val lastAtMillis: Long?) {
    /** Cooling off enough to deserve a visit. */
    val slipping: Boolean get() = score < 40 || (trend == Trend.DECLINING && score < 70)
}

data class Notice(val id: String, val type: String, val title: String, val body: String, val read: Boolean, val atMillis: Long?, val contactName: String?)

/** The server's side of the owner's relationships and account: nudges, standing and notices. */
interface Relations {
    suspend fun nudges(): Loaded<List<Nudge>>
    /** Sends the nudge's drafted message on WhatsApp. Never retried by itself: a retry could send twice. */
    suspend fun send(nudgeId: String): Problem
    suspend fun dismiss(nudgeId: String): Problem
    suspend fun rewrite(nudgeId: String, instruction: String?): Problem
    suspend fun standings(): Loaded<List<Standing>>
    suspend fun notices(): Loaded<List<Notice>>
    /** Marks one notice read, or all of them when [id] is null. */
    suspend fun markRead(id: String?): Problem
}
