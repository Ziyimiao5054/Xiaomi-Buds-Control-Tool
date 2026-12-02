package dev.mibuds.control.service

import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState

/** Cycles 均衡听感 → 人声增强 → 低音增强 → 高音增强. */
class SoundPresetTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.soundPreset != null &&
        state.soundPreset != dev.mibuds.control.data.SoundPreset.BALANCED

    override fun subtitle(state: BudsUiState) = state.soundPreset?.label ?: "未读取"

    override fun apply() = BudsRepository.get(this).cycleSoundPreset()
}