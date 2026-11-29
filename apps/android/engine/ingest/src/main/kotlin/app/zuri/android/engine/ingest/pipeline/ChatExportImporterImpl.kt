package app.zuri.android.engine.ingest.pipeline

import androidx.room.withTransaction
import app.zuri.android.core.common.Clock
import app.zuri.android.core.common.UuidV7
import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.local.db.ConversationEntity
import app.zuri.android.data.local.db.MessageEntity
import app.zuri.android.data.local.db.ZuriDatabase
import app.zuri.android.domain.capture.ChatExportImporter
import app.zuri.android.domain.capture.ChatExportParse
import app.zuri.android.domain.capture.SourceKind
import app.zuri.android.domain.inbox.Direction
import app.zuri.android.domain.inbox.PlaceholderKind
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Brings a WhatsApp "Export chat" into the matching chat on the phone (or a new one). Messages are
 * dated by their WhatsApp time, including created_at, so an imported history never looks "new" to
 * auto-replies. Anything already stored (same direction, same text, within a minute) is skipped.
 */
class ChatExportImporterImpl(private val db: ZuriDatabase, private val clock: Clock) : ChatExportImporter {
    override suspend fun import(chatName: String, parsed: ChatExportParse, me: String?): Result<Int> = runCatching {
        val now = clock.nowMillis()
        val personal = checkNotNull(db.workspaceDao().personal()) { "Finish setting up Zuri first" }
        db.withTransaction {
            val conv = db.exportDao().chatsTitled(chatName.trim()).firstOrNull() ?: ConversationEntity(
                id = UuidV7.generate(clock), workspaceId = personal.id, sourceKind = SourceKind.WHATSAPP.name, packageName = "com.whatsapp",
                chatKey = "export:" + chatName.trim().lowercase(), title = chatName.trim(), isGroup = parsed.senders.size > 2, analyse = parsed.senders.size <= 2,
                lastMessageAt = parsed.messages.maxOfOrNull { it.sentAt } ?: now, unreadCount = 0, createdAt = now, updatedAt = now,
            ).also { db.conversationDao().insert(it) }
            val stored = db.exportDao().stored(conv.id)
            var added = 0
            for (m in parsed.messages) {
                val out = me != null && m.sender.equals(me, ignoreCase = true)
                val dir = if (out) Direction.OUTGOING.name else Direction.INCOMING.name
                val text = m.text.ifBlank { null }
                if (stored.any { s -> s.direction == dir && abs(s.sentAt - m.sentAt) <= 60_000 && (s.text ?: "") == (text ?: "") }) continue
                db.messageDao().insert(
                    MessageEntity(
                        id = UuidV7.generate(clock), conversationId = conv.id, workspaceId = conv.workspaceId, direction = dir,
                        senderKey = "export:" + m.sender.lowercase(), senderName = if (out) null else m.sender, text = text,
                        placeholderKind = if (m.media) PlaceholderKind.PHOTO.name else null, placeholderDetail = if (m.media) "From an exported chat" else null,
                        sentAt = m.sentAt, exactTime = true, fingerprint = sha("${conv.id}|$dir|${m.sentAt / 60_000}|${text.orEmpty()}"),
                        sourcePackage = "com.whatsapp", notificationKey = "export", notificationPostedAt = m.sentAt,
                        capturedAt = now, adapterVersion = 0, createdAt = m.sentAt, updatedAt = now,
                    ),
                )
                added++
            }
            ZuriLog.i("Ingest", "export_imported", "added" to added)
            added
        }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
