package dev.mibuds.control.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import dev.mibuds.control.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Base for the control-centre tiles: the tile mirrors the earbud state and cycles a setting when
 * tapped. State comes from [BudsRepository], so a tile works even when the app is not in front.
 */
abstract class BudsTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing: Job? = null

    /** Whether the tile should render as switched on. */
    protected abstract fun isActive(state: BudsUiState): Boolean

    /** Secondary line under the tile label; empty when the platform cannot show one. */
    protected abstract fun subtitle(state: BudsUiState): String

    /** Applies the next value; called only while the earbuds are connected. */
    protected abstract fun apply()

    override fun onStartListening() {
        super.onStartListening()
        observing?.cancel()
        observing = scope.launch {
            BudsRepository.get(this@BudsTileService).state.collectLatest(::render)
        }
    }

    override fun onStopListening() {
        observing?.cancel()
        observing = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = BudsRepository.get(this).state.value
        if (state.connection != ConnectionPhase.Ready) {
            Toast.makeText(this, "耳机未连接", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching { apply() }.onFailure { AppLog.e("BudsTileService", "tile action failed", it) }
        render(state)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render(state: BudsUiState) {
        val tile = qsTile ?: return
        tile.state = if (isActive(state)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle(state)
        }
        tile.updateTile()
    }
}
