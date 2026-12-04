package dev.mibuds.control.service

import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ModeCycles
import dev.mibuds.control.data.Scene

/** Commuting scene on/off; the airplane scene is chosen inside the app. */
class SceneTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.scene != null && state.scene != Scene.OFF

    override fun subtitle(state: BudsUiState): String = when (state.scene) {
        Scene.TRANSIT -> "公交地铁"
        Scene.AIRPLANE -> "飞机中"
        Scene.OFF, null -> "已关闭"
    }

    override fun preview(state: BudsUiState): Pair<Boolean, String> {
        val next = ModeCycles.nextSceneToggle(state.scene)
        return (next != Scene.OFF) to if (next == Scene.TRANSIT) "公交地铁" else "已关闭"
    }

    override fun apply() = BudsRepository.get(this).toggleScene()
}