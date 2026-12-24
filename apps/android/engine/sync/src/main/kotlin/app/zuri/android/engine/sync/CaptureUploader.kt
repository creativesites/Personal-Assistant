package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.local.db.SyncState
import app.zuri.android.data.local.db.ZuriDatabase
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi

/**
 * G5: messages this phone captured from WhatsApp notifications go to the owner's Zuri account,
 * so nothing the cloud session missed is lost. Only with the owner's consent (P4, off by default),
 * only from the WhatsApp app whose account is linked to Zuri (com.whatsapp: a WhatsApp Business
 * account on the same phone is a different number, and its chats must never land in the linked
 * account), never WhatsApp's own system notifications, and only from when it was turned on (plus 3 days). The server matches each capture to
 * the real WhatsApp message or keeps it; the feed then brings the canonical copy back, and the
 * local capture is replaced in place (FeedApplier).
 */
class CaptureUploader(private val db: ZuriDatabase, private val api: CloudApi, private val prefs: SyncPrefs, private val account: CloudAccountStore) {
    private val dao = db.cloudSyncDao()

    suspend fun run(maxBatches: Int = 5): Int {
        if (!prefs.upload() || account.token == null) return 0
        var done = 0
        repeat(maxBatches) {
            val candidates = dao.capturesToUpload(LINKED_PACKAGES, prefs.uploadSince(), BATCH)
            if (candidates.isEmpty()) return done
            // WhatsApp's own notices ("Backup in progress"...) are not messages: never offered again.
            val (system, rows) = candidates.partition { r -> isSystemNotice(db.conversationDao().byId(r.message.conversationId)?.title) }
            system.forEach { dao.setSyncState(it.message.id, SyncState.SYNCED.name) }
            val items = rows.mapNotNull { r ->
                val m = r.message
                val jid = r.chatKey.removePrefix("s:").takeIf { r.chatKey.startsWith("s:") && it.contains('@') }
                val item = CloudApi.DeviceItem(
                    clientId = m.id, source = "whatsapp",
                    chatKey = jid ?: db.conversationDao().byId(m.conversationId)?.title.orEmpty(), chatKeyKind = if (jid != null) "jid" else "title",
                    isGroup = r.isGroup, senderKey = m.senderKey, senderName = m.senderName, fromMe = m.direction == "OUTGOING",
                    text = m.text, placeholderKind = placeholder(m.placeholderKind), sentAt = m.sentAt, fingerprint = m.fingerprint,
                )
                fitToServer(item).also { if (it == null) dao.setSyncState(m.id, SyncState.SYNCED.name) }
            }
            if (items.isEmpty()) return@repeat
            val results = runCatching { api.uploadCaptures(CloudApi.DeviceBatch(account.deviceId, items)) }.getOrElse {
                // The server's reason comes after a long preamble that the log would cut off.
                val detail = it.message.orEmpty()
                ZuriLog.w("SYNC", "upload_failed", "detail" to detail.take(40), "reason" to detail.substringAfter("\"fieldErrors\":", "")); return done
            }
            for (res in results) {
                val state = when (res.status) {
                    "matched", "created" -> SyncState.SYNCED
                    // The server decides within 3 minutes; ask again next run.
                    "pending" -> SyncState.PENDING_PUSH
                    // Never merged automatically: kept for the owner to review.
                    "ambiguous" -> SyncState.CONFLICT
                    else -> SyncState.SYNCED // skipped: unknown chat or empty, nothing to retry
                }
                if (state != SyncState.PENDING_PUSH) dao.setSyncState(res.clientId, state.name)
            }
            // Pending ones stay LOCAL_ONLY and are offered again (the server is idempotent per clientId).
            done += results.count { it.status == "matched" || it.status == "created" }
            if (results.all { it.status == "pending" }) return done
        }
        return done
    }

    private fun placeholder(kind: String?): String? = when (kind) {
        "PHOTO" -> "photo"; "VIDEO", "GIF" -> "video"; "VOICE_NOTE", "AUDIO" -> "voice"; "STICKER" -> "sticker"
        "DOCUMENT" -> "document"; "LOCATION" -> "location"; "CONTACT_CARD" -> "contact"; else -> null
    }

    internal companion object {
        const val BATCH = 200
        /** The app whose WhatsApp account is linked to Zuri; other WhatsApp apps on the phone are other numbers. */
        val LINKED_PACKAGES = listOf("com.whatsapp")
        private val SYSTEM_TITLES = setOf("whatsapp", "whatsapp business", "backup in progress", "couldn't complete backup", "couldn’t complete backup")
        /**
         * The server checks a whole batch at once, so one item outside its limits would hold back every
         * other. Long values are cut to fit; an item with no chat or no time can never be placed (null).
         */
        fun fitToServer(item: CloudApi.DeviceItem): CloudApi.DeviceItem? {
            if (item.chatKey.isBlank() || item.sentAt <= 0) return null
            return item.copy(
                chatKey = item.chatKey.take(255), senderKey = item.senderKey?.take(255), senderName = item.senderName?.take(255),
                text = item.text?.take(20_000), fingerprint = item.fingerprint?.take(128),
            )
        }

        fun isSystemNotice(title: String?): Boolean = title == null || title.trim().lowercase() in SYSTEM_TITLES
    }
}
