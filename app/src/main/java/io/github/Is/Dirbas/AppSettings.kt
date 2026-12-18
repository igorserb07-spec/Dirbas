package io.github.Is.Dirbas

import android.content.Context
import io.github.Is.Dirbas.progress.DEFAULT_GOAL
import io.github.Is.Dirbas.progress.DAILY_GOALS
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal const val LEGACY_SETTINGS = "app_settings"
internal fun legacySettingsMigration(context: Context, name: String = LEGACY_SETTINGS) =
    SharedPreferencesMigration(context, name)

internal val Context.dirbasSettings by preferencesDataStore(
    name = "dirbas_settings",
    produceMigrations = { context -> listOf(legacySettingsMigration(context)) }
)

internal data class Settings(
    val darkTheme: Boolean = false,
    val selectedListId: Int? = null,
    val autoAdvance: Boolean = true,
    val reverseMode: Boolean = false,
    val audioDictation: Boolean = false,
    val dailyGoal: Int = DEFAULT_GOAL
)

internal object AppSettings {
    internal val darkTheme = booleanPreferencesKey("dark_theme")
    internal val selectedListId = intPreferencesKey("selected_list_id")
    internal val autoAdvance = booleanPreferencesKey("auto_advance")
    internal val reverseMode = booleanPreferencesKey("reverse_mode")
    internal val dailyGoal = intPreferencesKey("daily_goal")
    internal val audioDictation = booleanPreferencesKey("audio_dictation")

    fun observe(context: Context) = context.dirbasSettings.data.map(::decode).distinctUntilChanged()

    internal fun decode(prefs: Preferences) = Settings(
            darkTheme = prefs[darkTheme] ?: false,
            selectedListId = prefs[selectedListId]?.takeIf { it != -1 },
            autoAdvance = prefs[autoAdvance] ?: true,
            reverseMode = prefs[reverseMode] ?: false,
            audioDictation = prefs[audioDictation] ?: false,
            dailyGoal = prefs[dailyGoal]?.takeIf { it in DAILY_GOALS } ?: DEFAULT_GOAL
    )

    suspend fun <T> set(context: Context, key: Preferences.Key<T>, value: T?) {
        context.dirbasSettings.edit { prefs ->
            if (value == null) prefs.remove(key) else prefs[key] = value
        }
    }

    suspend fun clearSelectionIf(context: Context, id: Int) {
        context.dirbasSettings.edit { prefs ->
            if (prefs[selectedListId] == id) prefs.remove(selectedListId)
        }
    }
}
