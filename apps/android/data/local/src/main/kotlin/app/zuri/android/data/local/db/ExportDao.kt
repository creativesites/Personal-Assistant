package app.zuri.android.data.local.db

import androidx.room.Dao
import androidx.room.Query

/** Lookups for importing WhatsApp "Export chat" files (M14). */
@Dao
interface ExportDao {
    /** One-to-one WhatsApp chats with this exact title (case-insensitive), most recent first. */
    @Query(
        """SELECT * FROM conversation WHERE is_group = 0 AND deleted_at IS NULL AND package_name IN ('com.whatsapp', 'zuri.cloud')
           AND title = :title COLLATE NOCASE ORDER BY last_message_at DESC""",
    )
    suspend fun chatsTitled(title: String): List<ConversationEntity>

    /** What's already stored in a chat (time, direction, text) for de-duplication. */
    @Query("SELECT sent_at AS sentAt, direction, text FROM message WHERE conversation_id = :conversationId AND deleted_at IS NULL")
    suspend fun stored(conversationId: String): List<StoredMessage>
}

data class StoredMessage(val sentAt: Long, val direction: String, val text: String?)
