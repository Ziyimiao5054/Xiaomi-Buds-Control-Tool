package dev.mibuds.control.service

import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState

/** Cycles 关闭 → 降噪 → 通透. */
class AncModeTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.ancMode != dev.mibuds.control.data.AncMode.OFF

    override fun subtitle(state: BudsUiState) = state.ancMode.label

    override fun apply() = BudsRepository.get(this).cycleAncMode()
}