package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.rexDataStore: DataStore<Preferences> by preferencesDataStore(name = "rex_ai_settings")

enum class AiEngineMode(val label: String, val subtitle: String) {
    FIREBASE_AI_LOGIC(
        label = "Auto (Cloud + On-Device)",
        subtitle = "Uses Gemini AI when configured; runs full On-Device Reverse Engineering automatically"
    ),
    CUSTOM_ENDPOINT(
        label = "Custom AI Server (Optional)",
        subtitle = "Connect your own OpenAI-compatible, vLLM, or FastAPI endpoint"
    )
}

data class RexLocalSettings(
    val darkTheme: Boolean = true,
    val aiEngineMode: AiEngineMode = AiEngineMode.FIREBASE_AI_LOGIC,
    val customEndpointUrl: String = "",
    val customModelName: String = "qwen2.5-coder-32b-instruct",
    val customApiKey: String = "",
    val backendApiUrl: String = "",
    val pendingDisplayName: String = ""
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AI_ENGINE_MODE = stringPreferencesKey("ai_engine_mode")
        val CUSTOM_ENDPOINT_URL = stringPreferencesKey("custom_endpoint_url")
        val CUSTOM_MODEL_NAME = stringPreferencesKey("custom_model_name")
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val BACKEND_API_URL = stringPreferencesKey("backend_api_url")
        val PENDING_DISPLAY_NAME = stringPreferencesKey("pending_display_name")
    }

    val settingsFlow: Flow<RexLocalSettings> = context.rexDataStore.data.map { prefs ->
        val modeName = prefs[Keys.AI_ENGINE_MODE]
        val mode = AiEngineMode.entries.firstOrNull { it.name == modeName }
            ?: AiEngineMode.FIREBASE_AI_LOGIC
        RexLocalSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            aiEngineMode = mode,
            customEndpointUrl = prefs[Keys.CUSTOM_ENDPOINT_URL].orEmpty(),
            customModelName = prefs[Keys.CUSTOM_MODEL_NAME] ?: "qwen2.5-coder-32b-instruct",
            customApiKey = prefs[Keys.CUSTOM_API_KEY].orEmpty(),
            backendApiUrl = prefs[Keys.BACKEND_API_URL].orEmpty(),
            pendingDisplayName = prefs[Keys.PENDING_DISPLAY_NAME].orEmpty()
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.rexDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setAiEngineMode(mode: AiEngineMode) {
        context.rexDataStore.edit { it[Keys.AI_ENGINE_MODE] = mode.name }
    }

    suspend fun updateServerSettings(
        customEndpointUrl: String,
        customModelName: String,
        customApiKey: String,
        backendApiUrl: String
    ) {
        context.rexDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_ENDPOINT_URL] = customEndpointUrl.trim()
            prefs[Keys.CUSTOM_MODEL_NAME] = customModelName.trim().ifEmpty { "qwen2.5-coder-32b-instruct" }
            prefs[Keys.CUSTOM_API_KEY] = customApiKey.trim()
            prefs[Keys.BACKEND_API_URL] = backendApiUrl.trim()
        }
    }

    suspend fun setPendingDisplayName(name: String) {
        context.rexDataStore.edit { it[Keys.PENDING_DISPLAY_NAME] = name.trim().take(60) }
    }

    suspend fun consumePendingDisplayName(): String {
        val current = settingsFlow.first().pendingDisplayName.trim()
        if (current.isNotEmpty()) {
            context.rexDataStore.edit { it.remove(Keys.PENDING_DISPLAY_NAME) }
        }
        return current
    }
}
