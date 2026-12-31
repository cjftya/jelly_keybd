package com.core.jellykeybd.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.core.jellykeybd.geometry.DEFAULT_HEIGHT_DP
import com.core.jellykeybd.geometry.SavedPlacement
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.keyboardDataStore by preferencesDataStore("keyboard_settings")

enum class KeyboardTheme(val label: String) { SYSTEM("시스템"), LIGHT("라이트"), DARK("다크") }

enum class KoreanLayout(val label: String) { CHEONJIIN("천지인"), QWERTY("쿼티") }

data class KeyboardPreferences(
    val theme: KeyboardTheme = KeyboardTheme.SYSTEM,
    val fontScale: Float = 1f,
    val haptics: Int = 1,
    val repeatDelete: Boolean = true,
    val tapInterval: Int = 650,
    val placements: Map<String, SavedPlacement> = emptyMap(),
    val resetGeneration: Int = 0,
    val koreanLayout: KoreanLayout = KoreanLayout.CHEONJIIN,
    val showSuggestions: Boolean = false,
    val screenshotClipsSince: Long = 0L,
    val learnSuggestions: Boolean = true,
    val heightDp: Float? = null
)

class PreferencesRepository(context: Context) {
    private val store = context.applicationContext.keyboardDataStore
    private val koreanLayout = stringPreferencesKey("korean_layout")
    private val screenshots = androidx.datastore.preferences.core.longPreferencesKey("screenshot_clips_since")
    private val suggestions = booleanPreferencesKey("show_suggestions")
    private val learning = booleanPreferencesKey("learn_suggestions")
    private val theme = stringPreferencesKey("theme")
    private val font = floatPreferencesKey("font")
    private val haptics = intPreferencesKey("haptics")
    private val repeat = intPreferencesKey("repeat")
    private val interval = intPreferencesKey("interval")
    private val generation = intPreferencesKey("reset_generation")
    private val sharedHeight = floatPreferencesKey("keyboard_height_dp")
    private val placementPrefix = "placement_"

    val values = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }.map { preferences ->
        val placements = preferences.asMap().mapNotNull { (key, value) ->
            if (!key.name.startsWith(placementPrefix)) return@mapNotNull null
            val parts = (value as? String)?.split(',') ?: return@mapNotNull null
            if (parts.size !in 4..5) return@mapNotNull null
            val numbers = parts.map { it.toFloatOrNull()?.takeIf { number -> number.isFinite() } ?: return@mapNotNull null }
            val heightDp = numbers.getOrNull(4)?.takeIf { it > 0f }
            if (numbers[2] <= 0f || (parts.size == 5 && heightDp == null)) return@mapNotNull null
            key.name.removePrefix(placementPrefix) to SavedPlacement(numbers[0], numbers[1], numbers[2], numbers[3], heightDp)
        }.toMap()
        KeyboardPreferences(
            KeyboardTheme.entries.firstOrNull { it.name == preferences[theme] } ?: KeyboardTheme.SYSTEM,
            (preferences[font] ?: 1f).coerceIn(.8f, 1.3f),
            (preferences[haptics] ?: 1).coerceIn(0, 2),
            preferences[repeat] != 0,
            (preferences[interval] ?: 650).coerceIn(300, 1200),
            placements,
            preferences[generation] ?: 0,
            KoreanLayout.entries.firstOrNull { it.name == preferences[koreanLayout] } ?: KoreanLayout.CHEONJIIN,
            preferences[suggestions] ?: false,
            preferences[screenshots] ?: 0L,
            preferences[learning] ?: true,
            preferences[sharedHeight]?.takeIf { height -> height.isFinite() && height > 0f }
        )
    }

    suspend fun koreanLayout(value: KoreanLayout) { store.edit { it[koreanLayout] = value.name } }
    suspend fun suggestions(enabled: Boolean) { store.edit { it[suggestions] = enabled } }
    suspend fun learning(enabled: Boolean) { store.edit { it[learning] = enabled } }
    suspend fun screenshotClips(enabled: Boolean) { store.edit { it[screenshots] = if (enabled) System.currentTimeMillis() else 0L } }
    suspend fun theme(value: KeyboardTheme) { store.edit { it[theme] = value.name } }
    suspend fun font(value: Float) { store.edit { it[font] = value } }
    suspend fun haptics(value: Int) { store.edit { it[haptics] = value } }
    suspend fun repeat(value: Boolean) { store.edit { it[repeat] = if (value) 1 else 0 } }
    suspend fun interval(value: Int) { store.edit { it[interval] = value } }

    suspend fun savePlacement(profile: String, value: SavedPlacement?, expectedGeneration: Int) {
        store.edit {
            if ((it[generation] ?: 0) == expectedGeneration) {
                val requested = value?.heightDp ?: DEFAULT_HEIGHT_DP
                if (it[sharedHeight] != requested) it[sharedHeight] = requested
                val key = stringPreferencesKey(placementPrefix + profile)
                if (value == null) it.remove(key)
                else it[key] = (listOf(value.left, value.width, value.height, value.bottom) +
                    listOfNotNull(value.heightDp)).joinToString(",")
            }
        }
    }

    suspend fun resetPlacements() {
        store.edit { preferences ->
            preferences.remove(sharedHeight)
            preferences.asMap().keys.filter { it.name.startsWith(placementPrefix) }
                .forEach { preferences.remove(it) }
            preferences[generation] = (preferences[generation] ?: 0) + 1
        }
    }
}

