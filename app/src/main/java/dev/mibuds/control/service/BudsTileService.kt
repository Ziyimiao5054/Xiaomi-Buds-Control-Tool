package dev.mibuds.control.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ConnectionPhase
import android.os.Build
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

    private companion object {
        const val CLICK_DEBOUNCE_MS = 300L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing: Job? = null
    private var lastClickAt = 0L

    /** Whether the tile should render as switched on. */
    protected abstract fun isActive(state: BudsUiState): Boolean

    /** Secondary line under the tile label; empty when the platform cannot show one. */
    protected abstract fun subtitle(state: BudsUiState): String

    /** Applies the next value; runs once the control channel is ready. */
    protected abstract fun apply()

    /**
     * What the tile shows immediately after a tap: `active` and the subtitle. The earbuds may take
     * a while to confirm — or the channel may still be opening — so the tile must not wait for them.
     */
    protected abstract fun preview(state: BudsUiState): Pair<Boolean, String>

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
        // 控制中心的手感容易被连点触发两次：300ms 内的重复点击视为同一次。
        val now = System.currentTimeMillis()
        if (now - lastClickAt < CLICK_DEBOUNCE_MS) {
            AppLog.d("BudsTileService", "${javaClass.simpleName} click ignored (debounce)")
            return
        }
        lastClickAt = now
        val repository = BudsRepository.get(this)
        val state = repository.state.value
        AppLog.d("BudsTileService", "${javaClass.simpleName} click@${System.currentTimeMillis()} connection=${state.connection}")

        // 1. 立刻显示点击后的结果，不等耳机回报。
        val (active, subtitle) = preview(state)
        qsTile?.let { tile ->
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
            tile.updateTile()
        }

        // 2. 通道没就绪就排队，等握手完成后下发，而不是丢掉这次点击。
        repository.runWhenConnected { ready ->
            AppLog.d("BudsTileService", "${javaClass.simpleName} apply@${System.currentTimeMillis()}")
            runCatching { apply() }
                .onFailure { AppLog.e("BudsTileService", "tile action failed", it) }
            render(ready.state.value)
        }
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
