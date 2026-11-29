package app.zuri.android.engine.sync

import app.zuri.android.core.common.ZuriLog
import app.zuri.android.data.remote.CloudAccountStore
import app.zuri.android.data.remote.CloudApi
import app.zuri.android.domain.cloud.CloudAdvisor

/**
 * Ask Zuri through the owner's cloud Advisor: one session for personal questions and one for
 * business ones, created on first use and kept. The server reads the whole account (every chat,
 * profile and business record), so its answers go further than the phone's own search.
 */
class CloudAdvisorImpl(private val api: CloudApi, private val prefs: SyncPrefs, private val account: CloudAccountStore) : CloudAdvisor {
    override suspend fun ask(question: String, business: Boolean): String? {
        if (account.token == null || !prefs.enabled() || !prefs.cloudAsk()) return null
        return try {
            val id = prefs.advisorSession(business) ?: create(business)
            try {
                api.advisorAsk(id, question)
            } catch (e: CloudApi.HttpError) {
                if (e.code != 404) throw e
                // The session was archived on the web: start a fresh one.
                api.advisorAsk(create(business), question)
            }.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            ZuriLog.w("ASK", "cloud_failed", "detail" to (e.message ?: e.javaClass.simpleName).take(120))
            null
        }
    }

    private suspend fun create(business: Boolean): String {
        val id = api.createAdvisorSession(if (business) "business" else "relationship", if (business) "Business (phone)" else "Ask Zuri (phone)")
        prefs.setAdvisorSession(business, id)
        return id
    }
}
