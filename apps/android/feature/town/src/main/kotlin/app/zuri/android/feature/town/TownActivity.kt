package app.zuri.android.feature.town

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PersistableBundle
import android.os.Process
import android.os.RemoteException
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import org.godotengine.godot.Godot
import org.godotengine.godot.GodotActivity
import org.godotengine.godot.plugin.GodotPlugin

/**
 * Zuri Town: the Godot world, in its own `:town` process. Godot can only start once per process and
 * ends its process when it quits, so this keeps Zuri itself safe from both. The process holds no
 * database: everything it shows comes from the app over [TownProtocol] while it is on screen.
 */
class TownActivity : GodotActivity() {
    private var plugin: ZuriTownPlugin? = null
    private var app: Messenger? = null
    private var bound = false
    /** True once the game has asked for data; until then messages are only kept. */
    private var gameReady = false
    private var snapshot: String? = null
    private var awaitingSend: String? = null
    private var wantsBusiness = false

    /** The preview build ships no bridge service, so the game runs its invented town. */
    private val connected by lazy { packageManager.resolveService(bridgeIntent(), 0) != null }

    private val inbox = Messenger(Handler(Looper.getMainLooper()) { onApp(it); true })

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            app = Messenger(service)
            tell(TownProtocol.SHOWN)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            app = null
            awaitingSend?.let { plugin?.sendDone(it, false, "Zuri was interrupted. Check the chat before trying again.") }
            awaitingSend = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Private until the app says the owner turned screenshot blocking off.
        if (connected) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        super.onCreate(savedInstanceState)
    }

    override fun getHostPlugins(engine: Godot): Set<GodotPlugin> =
        if (connected) setOf(ZuriTownPlugin(engine, this).also { plugin = it }) else emptySet()

    override fun onStart() {
        super.onStart()
        if (connected) bound = bindService(bridgeIntent(), connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        if (bound) {
            tell(TownProtocol.HIDDEN)
            unbindService(connection)
            bound = false
            app = null
        }
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        // One engine per process: the next visit starts clean.
        Process.killProcess(Process.myPid())
    }

    private fun bridgeIntent() = Intent(TownProtocol.ACTION_BRIDGE).setPackage(packageName)

    private fun tell(what: Int, data: Bundle.() -> Unit = {}): Boolean {
        val target = app ?: return false
        val message = Message.obtain(null, what)
        message.data = Bundle().apply(data)
        message.replyTo = inbox
        return try {
            target.send(message)
            true
        } catch (e: RemoteException) {
            false
        }
    }

    private fun onApp(message: Message) {
        val data = message.data
        when (message.what) {
            TownProtocol.SNAPSHOT -> {
                snapshot = data.getString(TownProtocol.JSON)
                if (gameReady) snapshot?.let { plugin?.snapshotChanged(it) }
            }
            TownProtocol.BUSINESS_READY -> plugin?.businessReady(data.getString(TownProtocol.JSON).orEmpty())
            TownProtocol.DRAFTS_READY -> plugin?.draftsReady(data.getString(TownProtocol.ID).orEmpty(), data.getString(TownProtocol.JSON).orEmpty())
            TownProtocol.SEND_DONE -> {
                awaitingSend = null
                plugin?.sendDone(data.getString(TownProtocol.ID).orEmpty(), data.getBoolean(TownProtocol.OK), data.getString(TownProtocol.MESSAGE).orEmpty())
            }
            TownProtocol.SCREEN -> {
                if (data.getBoolean(TownProtocol.SECURE, true)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (wantsBusiness) tell(TownProtocol.BUSINESS)
            }
            // Zuri locked while we were away: leave, and the app underneath shows its lock screen.
            TownProtocol.LOCKED -> finish()
        }
    }

    // Called by the plugin, already on the main thread.

    internal fun gameIsReady() {
        gameReady = true
        snapshot?.let { plugin?.snapshotChanged(it) }
    }

    internal fun startAt(): String = intent?.getStringExtra(TownProtocol.EXTRA_START).orEmpty()

    /** Asked again once the app says it is ready, in case the game asked first. */
    internal fun requestBusiness() {
        wantsBusiness = true
        tell(TownProtocol.BUSINESS)
    }

    internal fun requestDrafts(id: String) {
        tell(TownProtocol.DRAFTS) { putString(TownProtocol.ID, id) }
    }

    internal fun send(id: String, text: String) {
        awaitingSend = id
        if (!tell(TownProtocol.SEND) { putString(TownProtocol.ID, id); putString(TownProtocol.TEXT, text) }) {
            awaitingSend = null
            plugin?.sendDone(id, false, "That didn't send. You can reply in the chat instead.")
        }
    }

    internal fun later(id: String) {
        tell(TownProtocol.LATER) { putString(TownProtocol.ID, id) }
    }

    /** Leaves the town for the chat itself; [copy] goes to the clipboard first, to paste there. */
    internal fun openChat(id: String, copy: String) {
        if (copy.isNotEmpty()) {
            val clip = ClipData.newPlainText("Reply", copy)
            // Keep the words out of the clipboard preview.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
            }
            getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        }
        tell(TownProtocol.OPEN_CHAT) { putString(TownProtocol.ID, id) }
        finish()
    }

    /** Leaves the town for another part of the app. */
    internal fun openPlace(place: String) {
        tell(TownProtocol.OPEN_PLACE) { putString(TownProtocol.ID, place) }
        finish()
    }

    internal fun haptic(kind: String) {
        val effect = when {
            kind == "success" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.CONFIRM
            kind == "warn" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.REJECT
            kind == "tick" -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
        window.decorView.performHapticFeedback(effect)
    }
}
