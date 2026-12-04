package dev.mibuds.control.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tile toggles are two-state on purpose: a three-state cycle reads as a dead press. */
class ModeCyclesTest {

    @Test
    fun `anc toggle only has two states`() {
        assertEquals(AncMode.NOISE_CANCELLING, ModeCycles.nextAncToggle(AncMode.OFF))
        assertEquals(AncMode.OFF, ModeCycles.nextAncToggle(AncMode.NOISE_CANCELLING))
        // 通透不是磁贴的目标状态，按一下就回到降噪，而不是先落到关闭
        assertEquals(AncMode.NOISE_CANCELLING, ModeCycles.nextAncToggle(AncMode.TRANSPARENCY))
        assertEquals(AncMode.NOISE_CANCELLING, ModeCycles.nextAncToggle(null))
    }

    @Test
    fun `scene toggle only has two states`() {
        assertEquals(Scene.TRANSIT, ModeCycles.nextSceneToggle(Scene.OFF))
        assertEquals(Scene.TRANSIT, ModeCycles.nextSceneToggle(null))
        assertEquals(Scene.OFF, ModeCycles.nextSceneToggle(Scene.TRANSIT))
        // 飞机只在应用内设置，磁贴上按一下直接回到关闭
        assertEquals(Scene.OFF, ModeCycles.nextSceneToggle(Scene.AIRPLANE))
    }

    @Test
    fun `preset cycle skips custom and wraps`() {
        assertEquals(SoundPreset.VOICE, ModeCycles.nextSoundPreset(SoundPreset.BALANCED))
        assertEquals(SoundPreset.BASS, ModeCycles.nextSoundPreset(SoundPreset.VOICE))
        assertEquals(SoundPreset.TREBLE, ModeCycles.nextSoundPreset(SoundPreset.BASS))
        assertEquals(SoundPreset.BALANCED, ModeCycles.nextSoundPreset(SoundPreset.TREBLE))
        // 自定义不在循环里，从它出发回到均衡听感
        assertEquals(SoundPreset.BALANCED, ModeCycles.nextSoundPreset(SoundPreset.CUSTOM))
        assertEquals(SoundPreset.BALANCED, ModeCycles.nextSoundPreset(null))
    }
}
