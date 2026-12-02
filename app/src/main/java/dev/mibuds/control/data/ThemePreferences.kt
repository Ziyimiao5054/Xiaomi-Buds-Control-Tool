package dev.mibuds.control.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * UI-only preferences. Kept apart from [BudsRepository] on purpose: theme choices are local
 * and must not be confused with the earbud state that comes from the device.
 */
class ThemePreferences private constructor(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("ui_theme", Context.MODE_PRIVATE)

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC_COLOR, true))

    /** `true` = follow the Android wallpaper scheme (API 31+); `false` = Primary95 brand palette. */
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _dynamicColor.value = enabled
    }

    companion object {
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"

        @Volatile
        private var instance: ThemePreferences? = null

        fun get(context: Context): ThemePreferences =
            instance ?: synchronized(this) {
                instance ?: ThemePreferences(context).also { instance = it }
            }
    }
}
