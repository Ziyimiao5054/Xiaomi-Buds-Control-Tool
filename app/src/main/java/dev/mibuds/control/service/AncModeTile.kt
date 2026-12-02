package dev.mibuds.control.service

import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.BudsRepository
import dev.mibuds.control.data.BudsUiState
import dev.mibuds.control.data.ModeCycles

/** Noise cancelling on/off. Transparency is chosen in the app, not here. */
class AncModeTile : BudsTileService() {

    override fun isActive(state: BudsUiState) = state.ancMode == AncMode.NOISE_CANCELLING

    override fun subtitle(state: BudsUiState): String = when (state.ancMode) {
        AncMode.NOISE_CANCELLING -> "已开启"
        AncMode.TRANSPARENCY -> "通透中"
        AncMode.OFF -> "已关闭"
    }

    override fun preview(state: BudsUiState): Pair<Boolean, String> {
        val next = ModeCycles.nextAncToggle(state.ancMode)
        return (next == AncMode.NOISE_CANCELLING) to
            if (next == AncMode.NOISE_CANCELLING) "已开启" else "已关闭"
    }

    override fun apply() = BudsRepository.get(this).toggleAncMode()
}