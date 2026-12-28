package com.bhnotes.app.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bhnotes.app.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Top-level singleton Preferences DataStore delegate for app settings.
 * Keeping a single instance per process avoids DataStore runtime exceptions.
 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = ThemePreferences.DATASTORE_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * DataStore-backed persistence for theme preference (`LIGHT` / `DARK` / `SYSTEM`).
 */
class ThemePreferences(private val context: Context) {

    val themeMode: Flow<ThemeMode> = context.settingsDataStore.data
        .catch { throwable ->
            if (throwable is IOException) {
                emit(emptyPreferences())
            } else {
                throw throwable
            }
        }
        .map { prefs ->
            ThemeMode.fromStorageValue(prefs[KEY_THEME_MODE])
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    companion object {
        const val DATASTORE_NAME = "settings"
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
