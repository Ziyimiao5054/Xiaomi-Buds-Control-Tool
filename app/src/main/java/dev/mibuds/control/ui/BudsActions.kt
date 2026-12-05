package dev.mibuds.control.ui

import dev.mibuds.control.data.AncMode
import dev.mibuds.control.data.Ear
import dev.mibuds.control.data.GestureAction
import dev.mibuds.control.data.GestureType
import dev.mibuds.control.data.AudioMode
import dev.mibuds.control.data.Scene
import dev.mibuds.control.data.SoundMode
import dev.mibuds.control.data.SoundPreset
import dev.mibuds.control.data.TransparencyLevel

/**
 * Everything the screen can ask the session to do. Kept as one object so the screen never
 * touches Bluetooth types and stays previewable.
 *
 * Note there is no `connect`: the system Bluetooth owns the link, the app only takes over the
 * control channel once the earbuds are already connected.
 */
class BudsActions(
    val disconnect: () -> Unit = {},
    val setAncMode: (AncMode) -> Unit = {},
    val setAncLevel: (Int) -> Unit = {},
    val setTransparencyLevel: (TransparencyLevel) -> Unit = {},
    val setSmartAnc: (Boolean) -> Unit = {},
    val setScene: (Scene) -> Unit = {},
    val setAdaptiveSound: (Boolean) -> Unit = {},
    val setMultipoint: (Boolean) -> Unit = {},
    val setSoundMode: (SoundMode) -> Unit = {},
    val setSoundPreset: (SoundPreset) -> Unit = {},
    val setEqGain: (Int, Int) -> Unit = { _, _ -> },
    val setEqGains: (List<Int>) -> Unit = {},
    val setGesture: (GestureType, Ear, GestureAction) -> Unit = { _, _, _ -> },
    val toggleLongPressCycle: (Ear, Int) -> Unit = { _, _ -> },
    val resetEq: () -> Unit = {},
    val setAudioMode: (AudioMode) -> Unit = {},
    val setHeadTracking: (Boolean) -> Unit = {},
    val setFindBuds: (Boolean) -> Unit = {},
    val refreshConfigs: () -> Unit = {},
    val sweepConfigs: () -> Unit = {},
    val clearMessages: () -> Unit = {},
)
