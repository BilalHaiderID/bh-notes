package com.bhnotes.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Race-safe, parameterized Room DAO for notes (DATABASE_SPEC.md v1.0).
 *
 * Rules strictly enforced:
 * - Never use `OnConflictStrategy.REPLACE` (prevents resurrecting deleted notes).
 * - Content edits, pin toggles, and category assignments are separate queries
 *   so `updated_at` changes ONLY on title/body edits (ADR-003).
 * - All update/delete operations return affected row counts so `0` rows
 *   signals a stale/deleted note cleanly.
 */
@Dao
interface NoteDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNote(note: NoteEntity): Long

    /**
     * Updates note content ONLY (`title` / `body`) and bumps `updated_at`.
     * Returns affected row count (`0` means the note was already deleted).
     */
    @Query(
        """
        UPDATE notes
        SET title = :title, body = :body, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateNoteContent(
        id: Long,
        title: String,
        body: String,
        updatedAt: Long,
    ): Int

    /**
     * Assigns or clears `category_id` without altering `updated_at`.
     */
    @Query("UPDATE notes SET category_id = :categoryId WHERE id = :id")
    suspend fun updateNoteCategory(id: Long, categoryId: Long?): Int

    /**
     * Toggles `is_pinned` without altering `updated_at`.
     */
    @Query("UPDATE notes SET is_pinned = :isPinned WHERE id = :id")
    suspend fun updateNotePin(id: Long, isPinned: Boolean): Int

    /**
     * Deletes a single note by ID. Returns affected row count.
     */
    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long): Int

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getNoteById(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeNoteById(id: Long): Flow<NoteEntity?>

    /**
     * Reactive feed query supporting optional category filtering and escaped `LIKE` search.
     *
     * @param filterMode `0` = All notes, `1` = Uncategorized (`category_id IS NULL`),
     *   `2` = Specific category (`category_id = :categoryId`).
     * @param categoryId Used only when [filterMode] is `2`.
     * @param likePattern Pre-escaped SQLite `LIKE` pattern (e.g. `"%foo\_bar%"`) with
     *   `\` as the escape character, or `null` when no search filter is active.
     */
    @Query(
        """
        SELECT * FROM notes
        WHERE (
            :filterMode = 0
            OR (:filterMode = 1 AND category_id IS NULL)
            OR (:filterMode = 2 AND category_id = :categoryId)
        )
        AND (
            :likePattern IS NULL
            OR title LIKE :likePattern ESCAPE '\'
            OR body LIKE :likePattern ESCAPE '\'
        )
        ORDER BY is_pinned DESC, updated_at DESC
        """,
    )
    fun observeNotes(
        filterMode: Int,
        categoryId: Long?,
        likePattern: String?,
    ): Flow<List<NoteEntity>>

    companion object {
        const val FILTER_ALL = 0
        const val FILTER_UNCATEGORIZED = 1
        const val FILTER_BY_CATEGORY = 2
    }
}
