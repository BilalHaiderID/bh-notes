package com.bhnotes.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * BH Notes Room Database (v1.0 — DATABASE_SPEC.md).
 *
 * - `exportSchema = true` exports `1.json` via the Room Gradle plugin for
 *   `MigrationTestHelper` verification.
 * - WAL journaling is enabled by default by Room.
 * - Foreign-key enforcement is automatically enabled when `@ForeignKey` is declared.
 * - Never enable `fallbackToDestructiveMigration()` in release builds.
 */
@Database(
    entities = [
        NoteEntity::class,
        CategoryEntity::class,
    ],
    version = BhNotesDatabase.DATABASE_VERSION,
    exportSchema = true,
)
abstract class BhNotesDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    abstract fun categoryDao(): CategoryDao

    companion object {
        const val DATABASE_VERSION = 1
        const val DATABASE_NAME = "bh_notes.db"
    }
}
