package dev.mibuds.control.service

import dev.mibuds.control.data.AudioMode
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState

/** Toggles head tracking; enabling it switches spatial audio to Xiaomi first. */
class HeadTrackingTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.headTracking == true

    override fun subtitle(state: BudsUiState): String = when {
        state.headTracking == true -> "已开启"
        state.audioMode != AudioMode.XIAOMI -> "需小米空间音频"
        else -> "已关闭"
    }

    override fun preview(state: BudsUiState): Pair<Boolean, String> {
        val next = state.headTracking != true
        return next to if (next) "已开启" else "已关闭"
    }

    override fun apply() {
        val repository = BudsRepository.get(this)
        repository.setHeadTrackingWithExclusive(repository.state.value.headTracking != true)
    }
}