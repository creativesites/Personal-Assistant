package app.zuri.android.engine.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Sync settings and bookkeeping (not secret: the cursor is an opaque position in the feed). */
class SyncPrefs(private val store: DataStore<Preferences>) {
    private val enabledKey = booleanPreferencesKey("enabled")
    private val cursorKey = stringPreferencesKey("cursor")
    private val lastSuccessKey = longPreferencesKey("last_success_at")
    private val lastErrorKey = stringPreferencesKey("last_error")
    private val wifiOnlyKey = booleanPreferencesKey("media_wifi_only")
    private val uploadKey = booleanPreferencesKey("upload_captures")
    private val uploadSinceKey = longPreferencesKey("upload_since")

    val data: Flow<Preferences> get() = store.data

    suspend fun enabled() = store.data.first()[enabledKey] ?: false
    suspend fun setEnabled(on: Boolean) = store.edit { it[enabledKey] = on }
    suspend fun cursor(): String? = store.data.first()[cursorKey]
    suspend fun setCursor(c: String?) = store.edit { if (c == null) it.remove(cursorKey) else it[cursorKey] = c }
    suspend fun recordSuccess(at: Long) = store.edit { it[lastSuccessKey] = at; it.remove(lastErrorKey) }
    suspend fun recordError(msg: String) = store.edit { it[lastErrorKey] = msg }
    suspend fun wifiOnly() = store.data.first()[wifiOnlyKey] ?: true
    suspend fun setWifiOnly(on: Boolean) = store.edit { it[wifiOnlyKey] = on }
    /** P4 "Upload local data" for captured messages: off until the owner turns it on. */
    suspend fun upload() = store.data.first()[uploadKey] ?: false
    suspend fun uploadSince() = store.data.first()[uploadSinceKey] ?: 0L
    suspend fun setUpload(on: Boolean, now: Long) = store.edit { it[uploadKey] = on; if (on && it[uploadSinceKey] == null) it[uploadSinceKey] = now - 3 * 86_400_000L }
    fun uploadOf(p: Preferences) = p[uploadKey] ?: false
    suspend fun clear() = store.edit { it.clear() }
    private val memoryUploadedKey = longPreferencesKey("memory_uploaded_until")
    suspend fun memoryUploadedUntil() = store.data.first()[memoryUploadedKey] ?: 0L
    suspend fun setMemoryUploadedUntil(t: Long) = store.edit { it[memoryUploadedKey] = t }
    private val whatsAppPausedKey = booleanPreferencesKey("whatsapp_paused")
    /** The owner disconnected WhatsApp from this phone. */
    suspend fun whatsAppPaused() = store.data.first()[whatsAppPausedKey] ?: false
    suspend fun setWhatsAppPaused(on: Boolean) = store.edit { it[whatsAppPausedKey] = on }
    private val cloudDraftsKey = booleanPreferencesKey("cloud_ai_drafts")
    private val cloudAskKey = booleanPreferencesKey("cloud_ai_ask")
    /** Reply drafts and auto-replies by the cloud engine (on by default once connected). */
    suspend fun cloudDrafts() = store.data.first()[cloudDraftsKey] ?: true
    suspend fun cloudAsk() = store.data.first()[cloudAskKey] ?: true
    fun cloudDraftsOf(p: Preferences) = p[cloudDraftsKey] ?: true
    fun cloudAskOf(p: Preferences) = p[cloudAskKey] ?: true
    suspend fun setCloudUse(drafts: Boolean, ask: Boolean) = store.edit { it[cloudDraftsKey] = drafts; it[cloudAskKey] = ask }
    /** The owner's Advisor session on the server, one for personal and one for business questions. */
    suspend fun advisorSession(business: Boolean): String? = store.data.first()[stringPreferencesKey(if (business) "advisor_business" else "advisor_personal")]
    suspend fun setAdvisorSession(business: Boolean, id: String?) = store.edit {
        val k = stringPreferencesKey(if (business) "advisor_business" else "advisor_personal")
        if (id == null) it.remove(k) else it[k] = id
    }

    fun enabledOf(p: Preferences) = p[enabledKey] ?: false
    fun lastSuccessOf(p: Preferences) = p[lastSuccessKey]
    fun lastErrorOf(p: Preferences) = p[lastErrorKey]
    fun wifiOnlyOf(p: Preferences) = p[wifiOnlyKey] ?: true
}
