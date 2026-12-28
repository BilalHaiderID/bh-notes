package com.bhnotes.app.di

import android.content.Context
import androidx.room.Room
import com.bhnotes.app.data.local.db.BhNotesDatabase
import com.bhnotes.app.data.local.prefs.ThemePreferences
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.data.repository.CategoryRepositoryImpl
import com.bhnotes.app.data.repository.NotesRepository
import com.bhnotes.app.data.repository.NotesRepositoryImpl
import com.bhnotes.app.data.repository.ThemeRepository
import com.bhnotes.app.data.repository.ThemeRepositoryImpl
import com.bhnotes.app.data.util.Clock
import com.bhnotes.app.data.util.SystemClock
import com.bhnotes.app.data.util.TombstoneStore

/**
 * Manual dependency container for BH Notes (ADR-001).
 * Avoids Hilt/annotation-processing overhead and keeps build RAM minimal.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val clock: Clock = SystemClock()

    val tombstoneStore: TombstoneStore = TombstoneStore(clock = clock)

    val database: BhNotesDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            BhNotesDatabase::class.java,
            DATABASE_NAME,
        ).build()
        // NOTE: fallbackToDestructiveMigration() is intentionally NOT enabled (DATABASE_SPEC.md).
    }

    private val themePreferences: ThemePreferences by lazy {
        ThemePreferences(appContext)
    }

    val notesRepository: NotesRepository by lazy {
        NotesRepositoryImpl(
            noteDao = database.noteDao(),
            clock = clock,
            tombstoneStore = tombstoneStore,
        )
    }

    val categoryRepository: CategoryRepository by lazy {
        CategoryRepositoryImpl(
            categoryDao = database.categoryDao(),
            clock = clock,
        )
    }

    val themeRepository: ThemeRepository by lazy {
        ThemeRepositoryImpl(
            themePreferences = themePreferences,
        )
    }

    companion object {
        const val DATABASE_NAME = "bh_notes.db"
    }
}
