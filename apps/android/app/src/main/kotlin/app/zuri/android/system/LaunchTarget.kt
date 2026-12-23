package app.zuri.android.system

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Where a home-screen shortcut (M14) or a place in the town asked to open. Set by MainActivity from the "zuri.open" extra
 * and consumed by the shell once the app is unlocked, so a shortcut never skips the app lock.
 */
object LaunchTarget {
    val pending = MutableStateFlow<String?>(null)
    /** A chat to open, asked for from inside Zuri (the town). Never filled from an intent. */
    val chat = MutableStateFlow<String?>(null)
    fun from(intent: Intent?) { intent?.getStringExtra("zuri.open")?.let { pending.value = it; intent.removeExtra("zuri.open") } }
}
