package dev.mibuds.control.data

/**
 * Next values for the control-centre tiles.
 *
 * Pure functions so the tile can render the result of a tap immediately, before the earbuds have
 * answered, and so the repository applies exactly the same sequence.
 */
object ModeCycles {

    /**
     * Control-centre toggle: only two states. Anything that is not active noise cancelling turns
     * it on, and noise cancelling turns it off — transparency stays in the app, because a tile
     * that cycles three states passes through "off" and reads as a dead press.
     */
    fun nextAncToggle(current: AncMode?): AncMode =
        if (current == AncMode.NOISE_CANCELLING) AncMode.OFF else AncMode.NOISE_CANCELLING

    /**
     * Commuting tile: two states only. Any active scene counts as "on", so one tap turns it off —
     * including the airplane scene, which is otherwise chosen inside the app.
     */
    fun nextSceneToggle(current: Scene?): Scene =
        if (current != null && current != Scene.OFF) Scene.OFF else Scene.TRANSIT

    /** Custom is skipped: cycling into it would open the equaliser every fourth tap. */
    fun nextSoundPreset(current: SoundPreset?): SoundPreset {
        val order = listOf(
            SoundPreset.BALANCED,
            SoundPreset.VOICE,
            SoundPreset.BASS,
            SoundPreset.TREBLE,
        )
        val index = order.indexOf(current).takeIf { it >= 0 } ?: -1
        return order[(index + 1) % order.size]
    }
}
