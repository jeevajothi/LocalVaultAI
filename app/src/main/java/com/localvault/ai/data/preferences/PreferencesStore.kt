package com.localvault.ai.data.preferences

import android.content.Context
import com.localvault.ai.data.model.AppSettings
import com.localvault.ai.data.model.LlmBackend
import com.localvault.ai.data.model.SortOption
import com.localvault.ai.data.model.SortOrder
import com.localvault.ai.data.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences("localvault_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val viewMode = runCatching {
            ViewMode.valueOf(prefs.getString("view_mode", ViewMode.LIST.name)!!)
        }.getOrDefault(ViewMode.LIST)
        val sortOption = runCatching {
            SortOption.valueOf(prefs.getString("sort_option", SortOption.NAME.name)!!)
        }.getOrDefault(SortOption.NAME)
        val sortOrder = runCatching {
            SortOrder.valueOf(prefs.getString("sort_order", SortOrder.ASC.name)!!)
        }.getOrDefault(SortOrder.ASC)
        val backend = runCatching {
            LlmBackend.valueOf(prefs.getString("backend", LlmBackend.CPU.name)!!)
        }.getOrDefault(LlmBackend.CPU)
        val themeVal = if (prefs.contains("dark_override")) prefs.getBoolean("dark_override", true) else null

        return AppSettings(
            showHiddenFiles = prefs.getBoolean("show_hidden", false),
            defaultViewMode = viewMode,
            defaultSortOption = sortOption,
            defaultSortOrder = sortOrder,
            preferredBackend = backend,
            temperature = prefs.getFloat("temperature", 0.6f),
            topP = prefs.getFloat("top_p", 0.9f),
            topK = prefs.getInt("top_k", 20),
            maxContextChars = prefs.getInt("max_context_chars", 4500),
            autoIndexOnOpen = prefs.getBoolean("auto_index", true),
            darkThemeOverride = themeVal
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit().apply {
            putBoolean("show_hidden", updated.showHiddenFiles)
            putString("view_mode", updated.defaultViewMode.name)
            putString("sort_option", updated.defaultSortOption.name)
            putString("sort_order", updated.defaultSortOrder.name)
            putString("backend", updated.preferredBackend.name)
            putFloat("temperature", updated.temperature)
            putFloat("top_p", updated.topP)
            putInt("top_k", updated.topK)
            putInt("max_context_chars", updated.maxContextChars)
            putBoolean("auto_index", updated.autoIndexOnOpen)
            if (updated.darkThemeOverride == null) remove("dark_override")
            else putBoolean("dark_override", updated.darkThemeOverride)
            apply()
        }
    }
}
