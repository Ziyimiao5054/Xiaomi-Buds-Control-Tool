package dev.mibuds.control.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which optional features the interface shows.
 *
 * Older earbuds do not answer every configuration, so their owner can hide the controls that do
 * nothing on that model. Noise cancelling and transparency are the app's core and cannot be hidden.
 */
enum class Feature(val label: String) {
    SMART_ANC("智能降噪"),
    COMMUTE_SCENE("通勤场景"),
    ADAPTIVE_SOUND("自适应听感"),
    SPATIAL_AUDIO("空间音频"),
    HEAD_TRACKING("头部追踪"),
    SOUND_PRESET("音效模式"),
    EQUALIZER("十段均衡器"),
    FIND_BUDS("找回耳机"),
    GESTURES("触控"),
}

class FeaturePreferences(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("feature_visibility", Context.MODE_PRIVATE)

    private val _hidden = MutableStateFlow(load())
    val hidden: StateFlow<Set<Feature>> = _hidden.asStateFlow()

    fun isVisible(feature: Feature): Boolean = feature !in _hidden.value

    fun setVisible(feature: Feature, visible: Boolean) {
        val next = if (visible) _hidden.value - feature else _hidden.value + feature
        _hidden.value = next
        prefs.edit().putStringSet(KEY, next.map { it.name }.toSet()).apply()
    }

    private fun load(): Set<Feature> {
        val stored = prefs.getStringSet(KEY, emptySet()).orEmpty()
        return stored.mapNotNull { name -> Feature.entries.firstOrNull { it.name == name } }.toSet()
    }

    private companion object {
        const val KEY = "hidden_features"
    }
}
