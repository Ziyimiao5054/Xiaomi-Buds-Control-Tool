package dev.mibuds.control.service

import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState

/** Cycles 关闭 → 公交地铁 → 飞机. */
class SceneTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.scene != null && state.scene != dev.mibuds.control.data.Scene.OFF

    override fun subtitle(state: BudsUiState) = state.scene?.label ?: "未读取"

    override fun apply() = BudsRepository.get(this).cycleScene()
}