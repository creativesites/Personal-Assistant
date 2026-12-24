package app.zuri.android.system

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import app.zuri.android.core.common.ZuriLog
import app.zuri.android.core.security.applock.AppLockController
import app.zuri.android.domain.cloud.CloudSync
import app.zuri.android.domain.privacy.DeviceAccessInspector
import app.zuri.android.domain.settings.AppPreferencesRepository
import app.zuri.android.domain.settings.SecuritySettingsRepository
import app.zuri.android.feature.town.BusinessTown
import app.zuri.android.feature.town.TownProtocol
import app.zuri.android.feature.town.TownSend
import app.zuri.android.feature.town.TownSession
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's end of the line to Zuri Town (which runs in its own process). Not exported. It hands
 * out nothing unless onboarding is done and the app is unlocked, and it tells the app lock when
 * the town is on screen so that visiting it doesn't count as leaving Zuri.
 */
@AndroidEntryPoint
class TownBridgeService : Service() {
    @Inject lateinit var appLock: AppLockController
    @Inject lateinit var preferences: AppPreferencesRepository
    @Inject lateinit var security: SecuritySettingsRepository
    @Inject lateinit var access: DeviceAccessInspector
    // Lazy: creating these opens the database, which waits until the lock has been checked.
    @Inject lateinit var session: Lazy<TownSession>
    @Inject lateinit var cloudSync: Lazy<CloudSync>
    @Inject lateinit var business: Lazy<BusinessTown>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Never cancelled: a send the owner tapped finishes, and reports back, even after they leave. */
    private val sends = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var town: Messenger? = null
    private var feed: Job? = null
    /** True only between a successful [show] and the town going away. */
    private var open = false

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { handle(it); true })

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onUnbind(intent: Intent?): Boolean {
        hide()
        return false
    }

    override fun onDestroy() {
        hide()
        scope.cancel()
        super.onDestroy()
    }

    private fun handle(message: Message) {
        val data = message.data
        val id = data.getString(TownProtocol.ID).orEmpty()
        when (message.what) {
            TownProtocol.SHOWN -> { town = message.replyTo; show() }
            TownProtocol.HIDDEN -> hide()
            // Asked before the town is open: ignored, the town asks again once it is.
            TownProtocol.BUSINESS -> if (open && !appLock.locked.value) scope.launch {
                val json = withContext(Dispatchers.IO) { business.get().json() }
                if (open) tell(TownProtocol.BUSINESS_READY) { putString(TownProtocol.JSON, json) }
            }
            else -> {
                // Everything else needs an open, unlocked town.
                if (!open || appLock.locked.value) {
                    tell(TownProtocol.LOCKED)
                    return
                }
                when (message.what) {
                    TownProtocol.DRAFTS -> scope.launch {
                        val json = withContext(Dispatchers.IO) { session.get().drafts(id) }
                        tell(TownProtocol.DRAFTS_READY) { putString(TownProtocol.ID, id); putString(TownProtocol.JSON, json) }
                    }
                    TownProtocol.SEND -> send(id, data.getString(TownProtocol.TEXT).orEmpty())
                    TownProtocol.LATER -> session.get().later(id)
                    TownProtocol.OPEN_CHAT -> LaunchTarget.chat.value = id
                    TownProtocol.OPEN_PLACE -> if (id in TownProtocol.PLACES) LaunchTarget.pending.value = if (id == "documents") "documents-home" else id
                }
            }
        }
    }

    private fun show() {
        feed?.cancel()
        feed = scope.launch {
            val screen = try {
                if (!preferences.preferences.first().onboardingCompleted) null else security.settings.first()
            } catch (e: Exception) {
                ZuriLog.w("Town", "settings_unavailable", "error" to e.javaClass.simpleName)
                null
            }
            // Also covers a process that was restarted while the town stayed up: that is a cold start, so it locks.
            screen?.let { appLock.updateSettings(it, access.report().deviceLockConfigured) }
            if (screen == null || !appLock.onCompanionShown()) {
                tell(TownProtocol.LOCKED)
                return@launch
            }
            open = true
            tell(TownProtocol.SCREEN) { putBoolean(TownProtocol.SECURE, screen.blockScreenshots) }
            launch { appLock.locked.first { it }; open = false; tell(TownProtocol.LOCKED); feed?.cancel() }
            try {
                val live = withContext(Dispatchers.IO) { session.get() }
                cloudSync.get().syncNow()
                launch(Dispatchers.IO) { live.refresh() }
                live.snapshots().flowOn(Dispatchers.IO).collect { json ->
                    tell(TownProtocol.SNAPSHOT) { putString(TownProtocol.JSON, json) }
                }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                ZuriLog.e("Town", "feed_failed", e)
                tell(TownProtocol.LOCKED)
            }
        }
    }

    private fun hide() {
        open = false
        feed?.cancel()
        feed = null
        appLock.onCompanionHidden()
    }

    private fun send(id: String, text: String) {
        sends.launch {
            val result = withContext(Dispatchers.IO) { session.get().send(id, text) }
            tell(TownProtocol.SEND_DONE) {
                putString(TownProtocol.ID, id)
                putBoolean(TownProtocol.OK, result is TownSend.Sent)
                putString(TownProtocol.MESSAGE, (result as? TownSend.NotSent)?.message.orEmpty())
            }
        }
    }

    private fun tell(what: Int, data: Bundle.() -> Unit = {}) {
        val target = town ?: return
        val message = Message.obtain(null, what)
        message.data = Bundle().apply(data)
        try {
            target.send(message)
        } catch (e: RemoteException) {
            town = null
        }
    }
}
