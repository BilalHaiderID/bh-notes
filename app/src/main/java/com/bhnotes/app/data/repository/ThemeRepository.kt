package com.bhnotes.app.data.repository

import com.bhnotes.app.data.local.prefs.ThemePreferences
import com.bhnotes.app.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/**
 * Repository contract for reading and persisting the app theme mode.
 */
interface ThemeRepository {
    val themeMode: Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}

class ThemeRepositoryImpl(
    private val themePreferences: ThemePreferences,
) : ThemeRepository {

    override val themeMode: Flow<ThemeMode> = themePreferences.themeMode

    override suspend fun setThemeMode(mode: ThemeMode) {
        themePreferences.setThemeMode(mode)
    }
}
