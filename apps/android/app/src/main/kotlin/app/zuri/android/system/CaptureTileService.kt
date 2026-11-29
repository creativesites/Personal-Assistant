package app.zuri.android.system

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.zuri.android.R
import app.zuri.android.domain.capture.SourceSettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Quick Settings: pause or resume Zuri reading notifications, in one tap (M14). */
@AndroidEntryPoint
class CaptureTileService : TileService() {
    @Inject lateinit var sources: SourceSettingsRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() { scope.launch { show(sources.paused.first()) } }

    override fun onClick() {
        scope.launch {
            val paused = !sources.paused.first()
            sources.setPaused(paused)
            show(paused)
        }
    }

    private fun show(paused: Boolean) {
        val t = qsTile ?: return
        t.state = if (paused) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        t.label = getString(R.string.tile_label)
        t.subtitle = getString(if (paused) R.string.tile_paused else R.string.tile_listening)
        t.updateTile()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
