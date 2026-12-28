package com.bhnotes.app.data

import com.bhnotes.app.data.local.db.CategoryDao
import com.bhnotes.app.data.local.db.CategoryEntity
import com.bhnotes.app.data.local.db.CategoryWithCountRow
import com.bhnotes.app.data.local.db.NoteDao
import com.bhnotes.app.data.local.db.NoteEntity
import com.bhnotes.app.data.repository.CategoryRepositoryImpl
import com.bhnotes.app.data.repository.NotesRepositoryImpl
import com.bhnotes.app.data.util.Clock
import com.bhnotes.app.data.util.SqlEscaper
import com.bhnotes.app.data.util.TextValidators
import com.bhnotes.app.data.util.TombstoneStore
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.NoteFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests covering pure domain logic, validators, SQL escaping,
 * bounded tombstone lifecycle, and race-safe repository behavior.
 *
 * Covers: DB-04 (repo side), DB-05, DB-06 (escaper), DB-07, DB-08, DB-09, DB-11.
 */
class RepositoryLogicTest {

    private class FakeClock(var now: Long = 1_000L) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeNoteDao : NoteDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<NoteEntity>>(emptyList())
        var lastLikePattern: String? = null
        var updateContentCalls = 0
        var insertCalls = 0

        override suspend fun insertNote(note: NoteEntity): Long {
            insertCalls++
            val saved = note.copy(id = nextId++)
            items.value = items.value + saved
            return saved.id
        }

        override suspend fun updateNoteContent(
            id: Long,
            title: String,
            body: String,
            updatedAt: Long,
        ): Int {
            updateContentCalls++
            var updated = 0
            items.value = items.value.map { current ->
                if (current.id == id) {
                    updated++
                    current.copy(title = title, body = body, updatedAt = updatedAt)
                } else {
                    current
                }
            }
            return updated
        }

        override suspend fun updateNoteCategory(id: Long, categoryId: Long?): Int {
            var updated = 0
            items.value = items.value.map { current ->
                if (current.id == id) {
                    updated++
                    current.copy(categoryId = categoryId)
                } else {
                    current
                }
            }
            return updated
        }

        override suspend fun updateNotePin(id: Long, isPinned: Boolean): Int {
            var updated = 0
            items.value = items.value.map { current ->
                if (current.id == id) {
                    updated++
                    current.copy(isPinned = isPinned)
                } else {
                    current
                }
            }
            return updated
        }

        override suspend fun deleteNoteById(id: Long): Int {
            val before = items.value.size
            items.value = items.value.filterNot { it.id == id }
            return before - items.value.size
        }

        override suspend fun getNoteById(id: Long): NoteEntity? =
            items.value.firstOrNull { it.id == id }

        override fun observeNoteById(id: Long): Flow<NoteEntity?> =
            items.map { list -> list.firstOrNull { it.id == id } }

        override fun observeNotes(
            filterMode: Int,
            categoryId: Long?,
            likePattern: String?,
        ): Flow<List<NoteEntity>> {
            lastLikePattern = likePattern
            return items
        }
    }

    private class FakeCategoryDao : CategoryDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<CategoryEntity>>(emptyList())

        override fun observeCategoriesWithCount(): Flow<List<CategoryWithCountRow>> =
            items.map { list ->
                list.map { CategoryWithCountRow(it.id, it.name, it.createdAt, 0) }
            }

        override suspend fun getAllCategories(): List<CategoryEntity> = items.value

        override suspend fun getCategoryById(id: Long): CategoryEntity? =
            items.value.firstOrNull { it.id == id }

        override suspend fun insertCategory(category: CategoryEntity): Long {
            val saved = category.copy(id = nextId++)
            items.value = items.value + saved
            return saved.id
        }

        override suspend fun updateCategory(category: CategoryEntity): Int {
            var updated = 0
            items.value = items.value.map { current ->
                if (current.id == category.id) {
                    updated++
                    category
                } else {
                    current
                }
            }
            return updated
        }

        override suspend fun renameCategoryById(id: Long, name: String): Int {
            var updated = 0
            items.value = items.value.map { current ->
                if (current.id == id) {
                    updated++
                    current.copy(name = name)
                } else {
                    current
                }
            }
            return updated
        }

        override suspend fun deleteCategoryById(id: Long): Int {
            val before = items.value.size
            items.value = items.value.filterNot { it.id == id }
            return before - items.value.size
        }
    }

    // --- DB-06: SQLite LIKE escaping ---

    @Test
    fun sqlEscaper_escapesWildcardsAndBackslash() {
        assertEquals("100\\%\\_done\\\\ok", SqlEscaper.escapeLike("100%_done\\ok"))
        assertEquals("%100\\%\\_done\\\\ok%", SqlEscaper.toLikePattern("  100%_done\\ok  "))
        assertNull(SqlEscaper.toLikePattern("   "))
        assertNull(SqlEscaper.toLikePattern(null))
    }

    // --- DB-07: UTF-8 byte validation ---

    @Test
    fun textValidators_enforcesUtf8BytesForMultiByteEmoji() {
        // Each '😀' is 4 UTF-8 bytes; 131_073 emojis = 524_292 bytes (> 524_288 limit),
        // even though String.length (262_146) is far below 524_288.
        val hugeEmojiBody = "😀".repeat(131_073)
        assertTrue(TextValidators.validateBody(hugeEmojiBody) is AppError.Validation.BodyTooLarge)

        val validEmojiBody = "😀".repeat(100)
        assertNull(TextValidators.validateBody(validEmojiBody))
    }

    @Test
    fun textValidators_blankNoteAndCategoryBounds() {
        assertTrue(TextValidators.isBlankNote("   ", "\n\t"))
        assertFalse(TextValidators.isBlankNote("Hi", ""))
        assertTrue(
            TextValidators.validateCategoryName("   ").second is AppError.Validation.BlankCategoryName,
        )
        assertTrue(
            TextValidators.validateCategoryName("a".repeat(51)).second is AppError.Validation.CategoryNameTooLong,
        )
        assertEquals("Work", TextValidators.validateCategoryName("  Work  ").first)
    }

    // --- DB-11: Bounded TombstoneStore ---

    @Test
    fun tombstoneStore_evictsOldestBeyondMaxEntries() = runTest {
        val clock = FakeClock(0L)
        val store = TombstoneStore(clock = clock, maxEntries = 256, ttlMillis = 30L * 60L * 1_000L)

        for (id in 1L..260L) {
            store.markDeleted(id)
        }

        assertEquals(256, store.size())
        assertFalse(store.isDeleted(1L))
        assertFalse(store.isDeleted(4L))
        assertTrue(store.isDeleted(5L))
        assertTrue(store.isDeleted(260L))
    }

    @Test
    fun tombstoneStore_prunesExpiredEntriesAfterTtl() = runTest {
        val clock = FakeClock(10_000L)
        val store = TombstoneStore(clock = clock, maxEntries = 256, ttlMillis = 30L * 60L * 1_000L)

        store.markDeleted(42L)
        assertTrue(store.isDeleted(42L))

        clock.now += 30L * 60L * 1_000L
        assertFalse(store.isDeleted(42L))
        assertEquals(0, store.size())
    }

    // --- DB-05, DB-08, DB-09: NotesRepositoryImpl ---

    @Test
    fun notesRepository_skipsBlankInsertAndPreservesUpdatedAtRules() = runTest {
        val clock = FakeClock(1_000L)
        val dao = FakeNoteDao()
        val tombstones = TombstoneStore(clock)
        val repo = NotesRepositoryImpl(dao, clock, tombstones)

        val blankResult = repo.createNote("  ", "\n")
        assertTrue(blankResult is AppResult.Failure)
        assertEquals(0, dao.insertCalls)

        val created = repo.createNote("Title", "Body") as AppResult.Success
        val noteId = created.data

        // Unchanged content skips UPDATE and leaves updatedAt untouched.
        clock.now = 2_000L
        assertTrue(repo.updateNoteContent(noteId, "Title", "Body") is AppResult.Success)
        assertEquals(0, dao.updateContentCalls)
        assertEquals(1_000L, repo.getNoteById(noteId)?.updatedAt)

        // Pin toggle leaves updatedAt untouched.
        clock.now = 3_000L
        assertTrue(repo.updateNotePin(noteId, true) is AppResult.Success)
        assertEquals(true, repo.getNoteById(noteId)?.isPinned)
        assertEquals(1_000L, repo.getNoteById(noteId)?.updatedAt)

        // Category assignment leaves updatedAt untouched.
        clock.now = 4_000L
        assertTrue(repo.updateNoteCategory(noteId, 99L) is AppResult.Success)
        assertEquals(99L, repo.getNoteById(noteId)?.categoryId)
        assertEquals(1_000L, repo.getNoteById(noteId)?.updatedAt)

        // Actual content edit bumps updatedAt.
        clock.now = 5_000L
        assertTrue(repo.updateNoteContent(noteId, "Title", "Updated") is AppResult.Success)
        assertEquals(1, dao.updateContentCalls)
        assertEquals(5_000L, repo.getNoteById(noteId)?.updatedAt)
    }

    @Test
    fun notesRepository_deletedNoteIsNeverRecreatedByLateUpdate() = runTest {
        val clock = FakeClock(1_000L)
        val dao = FakeNoteDao()
        val tombstones = TombstoneStore(clock)
        val repo = NotesRepositoryImpl(dao, clock, tombstones)

        val noteId = (repo.createNote("A", "B") as AppResult.Success).data
        assertEquals(1, dao.insertCalls)

        val deleteResult = repo.deleteNote(noteId)
        assertTrue(deleteResult is AppResult.Success && deleteResult.data)
        assertTrue(tombstones.isDeleted(noteId))

        // Late content, pin, or category update must fail cleanly and NOT re-insert.
        val lateContent = repo.updateNoteContent(noteId, "A", "Late")
        assertTrue(lateContent is AppResult.Failure && lateContent.error is AppError.Domain.NoteNotFound)
        assertEquals(1, dao.insertCalls)
        assertNull(repo.getNoteById(noteId))
    }

    @Test
    fun notesRepository_observeNotesPassesEscapedLikePattern() = runTest {
        val clock = FakeClock(1_000L)
        val dao = FakeNoteDao()
        val repo = NotesRepositoryImpl(dao, clock, TombstoneStore(clock))

        repo.observeNotes(NoteFilter.All, "50%_off").first()
        assertEquals("%50\\%\\_off%", dao.lastLikePattern)
    }

    // --- DB-04 (repository side): CategoryRepositoryImpl ---

    @Test
    fun categoryRepository_rejectsUnicodeDuplicatesAndMissingRename() = runTest {
        val clock = FakeClock(1_000L)
        val repo = CategoryRepositoryImpl(FakeCategoryDao(), clock)

        val first = repo.createCategory("  Café  ")
        assertTrue(first is AppResult.Success)

        val dup = repo.createCategory("café")
        assertTrue(dup is AppResult.Failure && dup.error is AppError.Domain.DuplicateCategory)

        val missing = repo.renameCategory(999L, "Other")
        assertTrue(missing is AppResult.Failure && missing.error is AppError.Domain.CategoryNotFound)
    }
}
