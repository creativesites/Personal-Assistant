package app.zuri.android.feature.town

import org.godotengine.godot.Godot
import org.godotengine.godot.plugin.GodotPlugin
import org.godotengine.godot.plugin.SignalInfo
import org.godotengine.godot.plugin.UsedByGodot

/**
 * The "ZuriTown" singleton that `bridge.gd` talks to. Godot calls arrive on its render thread, so
 * each is handed to the activity on the main thread.
 */
class ZuriTownPlugin(godot: Godot, private val town: TownActivity) : GodotPlugin(godot) {
    private val snapshotChanged = SignalInfo("snapshot_changed", String::class.java)
    private val draftsReady = SignalInfo("drafts_ready", String::class.java, String::class.java)
    private val sendDone = SignalInfo("send_done", String::class.java, Boolean::class.javaObjectType, String::class.java)

    private val businessReady = SignalInfo("business_ready", String::class.java)

    override fun getPluginName() = "ZuriTown"

    override fun getPluginSignals(): Set<SignalInfo> = setOf(snapshotChanged, draftsReady, sendDone, businessReady)

    internal fun snapshotChanged(json: String) = emitSignal(snapshotChanged, json)
    internal fun draftsReady(id: String, json: String) = emitSignal(draftsReady, id, json)
    internal fun sendDone(id: String, ok: Boolean, message: String) = emitSignal(sendDone, id, ok, message)

    internal fun businessReady(json: String) = emitSignal(businessReady, json)

    @UsedByGodot fun startAt(): String = town.startAt()
    @UsedByGodot fun requestBusiness() = runOnHostThread { town.requestBusiness() }
    @UsedByGodot fun townReady() = runOnHostThread { town.gameIsReady() }
    @UsedByGodot fun requestDrafts(id: String) = runOnHostThread { town.requestDrafts(id) }
    @UsedByGodot fun send(id: String, text: String) = runOnHostThread { town.send(id, text) }
    @UsedByGodot fun later(id: String) = runOnHostThread { town.later(id) }
    @UsedByGodot fun openChat(id: String, text: String) = runOnHostThread { town.openChat(id, text) }
    @UsedByGodot fun openPlace(place: String) = runOnHostThread { town.openPlace(place) }
    @UsedByGodot fun closeTown() = runOnHostThread { town.finish() }
    @UsedByGodot fun haptic(kind: String) = runOnHostThread { town.haptic(kind) }
}
