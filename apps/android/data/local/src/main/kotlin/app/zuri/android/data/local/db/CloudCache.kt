package app.zuri.android.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/**
 * The last copy of a cloud read (Business Studio, M10), kept in the encrypted database so screens
 * still show something offline, labelled with when it was saved. Never edited locally.
 */
@Entity(tableName = "cloud_cache")
data class CloudCacheEntity(
    @PrimaryKey val key: String,
    val json: String,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)

@Dao
interface CloudCacheDao {
    @Upsert suspend fun put(e: CloudCacheEntity)
    @Query("SELECT * FROM cloud_cache WHERE `key` = :key") suspend fun get(key: String): CloudCacheEntity?
    @Query("DELETE FROM cloud_cache") suspend fun clear()
}
