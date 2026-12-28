package com.bhnotes.app.data.repository

import com.bhnotes.app.data.local.db.NoteDao
import com.bhnotes.app.data.local.db.NoteEntity
import com.bhnotes.app.data.util.Clock
import com.bhnotes.app.data.util.SqlEscaper
import com.bhnotes.app.data.util.TextValidators
import com.bhnotes.app.data.util.TombstoneStore
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.Note
import com.bhnotes.app.model.NoteFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Repository contract for offline note CRUD, filtering, and race-safe persistence.
 */
interface NotesRepository {
    fun observeNotes(filter: NoteFilter, searchQuery: String): Flow<List<Note>>
    fun observeNoteById(noteId: Long): Flow<Note?>
    suspend fun getNoteById(noteId: Long): Note?
    suspend fun createNote(
        title: String,
        body: String,
        categoryId: Long? = null,
    ): AppResult<Long>
    suspend fun updateNoteContent(
        noteId: Long,
        title: String,
        body: String,
    ): AppResult<Unit>
    suspend fun updateNoteCategory(
        noteId: Long,
        categoryId: Long?,
    ): AppResult<Unit>
    suspend fun updateNotePin(
        noteId: Long,
        isPinned: Boolean,
    ): AppResult<Unit>
    suspend fun deleteNote(noteId: Long): AppResult<Boolean>
}

/**
 * Race-safe implementation enforcing DATABASE_SPEC.md v1.0 & ADR-003/007/009/010:
 * - Per-note `Mutex` serializes updates and deletes on the same note.
 * - Explicit `@Insert` / targeted `UPDATE` (zero `REPLACE`).
 * - `0` affected rows transitions cleanly to `NoteNotFound` + tombstone (never re-inserts).
 * - `updated_at` changes ONLY on `title`/`body` edits.
 * - UTF-8 byte limits are validated before every DB write.
 * - Never logs note titles, bodies, or search queries.
 */
class NotesRepositoryImpl(
    private val noteDao: NoteDao,
    private val clock: Clock,
    private val tombstoneStore: TombstoneStore,
) : NotesRepository {

    private val lockMapMutex = Mutex()
    private val noteMutexes = LinkedHashMap<Long, Mutex>()

    override fun observeNotes(filter: NoteFilter, searchQuery: String): Flow<List<Note>> {
        val (filterMode, categoryId) = when (filter) {
            NoteFilter.All -> NoteDao.FILTER_ALL to null
            NoteFilter.Uncategorized -> NoteDao.FILTER_UNCATEGORIZED to null
            is NoteFilter.ByCategory -> NoteDao.FILTER_BY_CATEGORY to filter.categoryId
        }
        val likePattern = SqlEscaper.toLikePattern(searchQuery)
        return noteDao.observeNotes(
            filterMode = filterMode,
            categoryId = categoryId,
            likePattern = likePattern,
        ).map { rows -> rows.map(NoteEntity::toDomain) }
    }

    override fun observeNoteById(noteId: Long): Flow<Note?> =
        noteDao.observeNoteById(noteId).map { it?.toDomain() }

    override suspend fun getNoteById(noteId: Long): Note? =
        noteDao.getNoteById(noteId)?.toDomain()

    override suspend fun createNote(
        title: String,
        body: String,
        categoryId: Long?,
    ): AppResult<Long> {
        if (TextValidators.isBlankNote(title, body)) {
            return AppResult.Failure(AppError.Validation.BlankNote)
        }
        TextValidators.validateNoteContent(title, body)?.let { error ->
            return AppResult.Failure(error)
        }
        return runStorageCall {
            tombstoneStore.pruneExpired()
            val now = clock.nowMillis()
            val newId = noteDao.insertNote(
                NoteEntity(
                    title = title,
                    body = body,
                    categoryId = categoryId,
                    isPinned = false,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            AppResult.Success(newId)
        }
    }

    override suspend fun updateNoteContent(
        noteId: Long,
        title: String,
        body: String,
    ): AppResult<Unit> {
        TextValidators.validateNoteContent(title, body)?.let { error ->
            return AppResult.Failure(error)
        }
        return withNoteLock(noteId) {
            if (tombstoneStore.isDeleted(noteId)) {
                return@withNoteLock AppResult.Failure(AppError.Domain.NoteNotFound)
            }
            runStorageCall {
                val existing = noteDao.getNoteById(noteId)
                if (existing == null) {
                    tombstoneStore.markDeleted(noteId)
                    return@runStorageCall AppResult.Failure(AppError.Domain.NoteNotFound)
                }
                // Dirty-check: do not bump updated_at when content is unchanged.
                if (existing.title == title && existing.body == body) {
                    return@runStorageCall AppResult.Success(Unit)
                }
                val rowsUpdated = noteDao.updateNoteContent(
                    id = noteId,
                    title = title,
                    body = body,
                    updatedAt = clock.nowMillis(),
                )
                if (rowsUpdated == 0) {
                    tombstoneStore.markDeleted(noteId)
                    AppResult.Failure(AppError.Domain.NoteNotFound)
                } else {
                    AppResult.Success(Unit)
                }
            }
        }
    }

    override suspend fun updateNoteCategory(
        noteId: Long,
        categoryId: Long?,
    ): AppResult<Unit> = withNoteLock(noteId) {
        if (tombstoneStore.isDeleted(noteId)) {
            return@withNoteLock AppResult.Failure(AppError.Domain.NoteNotFound)
        }
        runStorageCall {
            val rowsUpdated = noteDao.updateNoteCategory(
                id = noteId,
                categoryId = categoryId,
            )
            if (rowsUpdated == 0) {
                tombstoneStore.markDeleted(noteId)
                AppResult.Failure(AppError.Domain.NoteNotFound)
            } else {
                AppResult.Success(Unit)
            }
        }
    }

    override suspend fun updateNotePin(
        noteId: Long,
        isPinned: Boolean,
    ): AppResult<Unit> = withNoteLock(noteId) {
        if (tombstoneStore.isDeleted(noteId)) {
            return@withNoteLock AppResult.Failure(AppError.Domain.NoteNotFound)
        }
        runStorageCall {
            val rowsUpdated = noteDao.updateNotePin(
                id = noteId,
                isPinned = isPinned,
            )
            if (rowsUpdated == 0) {
                tombstoneStore.markDeleted(noteId)
                AppResult.Failure(AppError.Domain.NoteNotFound)
            } else {
                AppResult.Success(Unit)
            }
        }
    }

    override suspend fun deleteNote(noteId: Long): AppResult<Boolean> = withNoteLock(noteId) {
        withContext(NonCancellable) {
            runStorageCall {
                val rowsDeleted = noteDao.deleteNoteById(noteId)
                tombstoneStore.markDeleted(noteId)
                AppResult.Success(rowsDeleted > 0)
            }
        }
    }

    private suspend fun <T> withNoteLock(noteId: Long, block: suspend () -> T): T {
        val mutex = lockMapMutex.withLock {
            noteMutexes.getOrPut(noteId) {
                if (noteMutexes.size >= MAX_LOCK_ENTRIES) {
                    val iterator = noteMutexes.entries.iterator()
                    if (iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
                Mutex()
            }
        }
        return mutex.withLock { block() }
    }

    private suspend fun <T> runStorageCall(block: suspend () -> AppResult<T>): AppResult<T> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Failure(
                AppError.Domain.StorageError(errorType = e.javaClass.simpleName),
            )
        }

    companion object {
        private const val MAX_LOCK_ENTRIES = 256
    }
}

private fun NoteEntity.toDomain(): Note = Note(
    id = id,
    title = title,
    body = body,
    categoryId = categoryId,
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
