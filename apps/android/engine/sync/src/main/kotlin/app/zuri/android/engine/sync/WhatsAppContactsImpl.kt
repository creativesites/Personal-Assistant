package app.zuri.android.engine.sync

import app.zuri.android.data.local.db.ZuriDatabase
import app.zuri.android.domain.cloud.WhatsAppContact
import app.zuri.android.domain.cloud.WhatsAppContacts

/** Searches the WhatsApp contacts synced from the account (cloud_contact), on the phone. */
class WhatsAppContactsImpl(private val db: ZuriDatabase) : WhatsAppContacts {
    override suspend fun search(query: String, limit: Int): List<WhatsAppContact> {
        val q = query.trim()
        // Numbers are matched on their digits too, so "0971 23" finds +260971234567.
        val digits = q.filter { it.isDigit() }.let { d -> if (d.startsWith("0") && d.length > 1) d.drop(1) else d }
        val rows = db.cloudSyncDao().searchWhatsApp(if (digits.length >= 4 && digits.length == q.count { it.isDigit() } && q.none { it.isLetter() }) digits else q, limit)
        return rows.map { WhatsAppContact(it.id, it.name ?: it.phone ?: "Unknown", it.phone, it.avatarTag) }
    }
}
