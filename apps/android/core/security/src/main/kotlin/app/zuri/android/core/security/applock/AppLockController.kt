package app.zuri.android.core.security.applock

import app.zuri.android.core.common.Clock
import app.zuri.android.domain.settings.SecuritySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decides when the UI is locked. Pure logic: the app feeds it lifecycle events and settings.
 * Locked on a cold start when app lock is on; re-locked when the app returns after the timeout.
 * If the device has no screen lock, the app can't authenticate, so it never locks (and Settings says so).
 */
class AppLockController(private val clock: Clock) {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var backgroundedAt: Long? = null
    private var appVisible = false
    /** A Zuri screen running in another process (the town) is being opened, or is on screen. */
    private var companionStarting = false
    private var companionShown = false
    private var settings: SecuritySettings = SecuritySettings()
    private var deviceCanAuthenticate: Boolean = true
    private var coldStartHandled = false

    fun updateSettings(settings: SecuritySettings, deviceCanAuthenticate: Boolean) {
        this.settings = settings
        this.deviceCanAuthenticate = deviceCanAuthenticate
        if (!coldStartHandled) {
            coldStartHandled = true
            _locked.value = shouldLockAtAll()
        } else if (!shouldLockAtAll()) {
            _locked.value = false
        }
    }

    fun onBackgrounded() {
        appVisible = false
        // Moving to Zuri's own screen in another process is not leaving Zuri.
        if (!companionStarting && !companionShown) backgroundedAt = clock.nowMillis()
        companionStarting = false
    }

    fun onForegrounded() {
        appVisible = true
        companionStarting = false
        lockIfAwayTooLong()
    }

    /** Call just before opening the town from an unlocked screen. */
    fun openingCompanion() {
        companionStarting = true
    }

    /** The town is on screen. Returns false if Zuri locked while the owner was away: show nothing. */
    fun onCompanionShown(): Boolean {
        lockIfAwayTooLong()
        companionStarting = false
        if (_locked.value) return false
        companionShown = true
        return true
    }

    /** The town left the screen. Unless Zuri's own screens are back, the owner is now away. */
    fun onCompanionHidden() {
        if (!companionShown) return
        companionShown = false
        if (!appVisible && backgroundedAt == null) backgroundedAt = clock.nowMillis()
    }

    private fun lockIfAwayTooLong() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (!shouldLockAtAll()) return
        val timeout = settings.lockTimeout.millis ?: return // ON_RESTART_ONLY
        if (clock.nowMillis() - since >= timeout) _locked.value = true
    }

    fun onAuthenticated() {
        _locked.value = false
    }

    private fun shouldLockAtAll() = settings.appLockEnabled && deviceCanAuthenticate
}
