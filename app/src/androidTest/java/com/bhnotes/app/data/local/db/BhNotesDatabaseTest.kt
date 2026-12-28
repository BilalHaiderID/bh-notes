package com.bhnotes.app.data.local.db

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Room/SQLite verification tests matching DATABASE_SPEC.md v1.0.
 *
 * Covers:
 * - DB-01: Explicit index names present in SQLite schema.
 * - DB-02: FK ON DELETE SET NULL preserves `updated_at`.
 * - DB-03: `COUNT(n.id)` returns 0 for empty categories.
 * - DB-04: ASCII (DB index) and Unicode (`@Transaction`) duplicate rejection.
 * - DB-05: `updated_at` updated ONLY on title/body edits.
 * - DB-06: Escaped `LIKE` search (`%`, `_`, `\`) combined with category filters.
 * - DB-08 (DAO layer): Zero-row UPDATE on deleted notes never resurrects rows.
 */
@RunWith(AndroidJUnit4::class)
class BhNotesDatabaseTest {

    private lateinit var database: BhNotesDatabase
    private lateinit var noteDao: NoteDao
    private lateinit var categoryDao: CategoryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, BhNotesDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        noteDao = database.noteDao()
        categoryDao = database.categoryDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun db01_explicitIndexNamesExist() {
        val noteIndexes = readIndexNames("notes")
        assertTrue(noteIndexes.contains("idx_notes_pin_updated"))
        assertTrue(noteIndexes.contains("idx_notes_category_pin_updated"))

        val categoryIndexes = readIndexNames("categories")
        assertTrue(categoryIndexes.contains("idx_categories_name_nocase"))
    }

    @Test
    fun db02_deletingCategorySetsNullAndPreservesUpdatedAt() = runTest {
        val catId = categoryDao.insertCategory(CategoryEntity(name = "Work", createdAt = 100L))
        val noteId = noteDao.insertNote(
            NoteEntity(
                title = "Report",
                body = "Quarterly summary",
                categoryId = catId,
                createdAt = 200L,
                updatedAt = 250L,
            ),
        )

        val deletedCategories = categoryDao.deleteCategoryById(catId)
        assertEquals(1, deletedCategories)

        val reloaded = noteDao.getNoteById(noteId)
        assertNotNull(reloaded)
        assertNull(reloaded!!.categoryId)
        assertEquals(250L, reloaded.updatedAt)
    }

    @Test
    fun db03_categoryCountsUseCountNoteId() = runTest {
        val emptyCatId = categoryDao.insertCategory(CategoryEntity(name = "Empty", createdAt = 100L))
        val usedCatId = categoryDao.insertCategory(CategoryEntity(name = "Used", createdAt = 101L))

        noteDao.insertNote(NoteEntity(title = "A", body = "1", categoryId = usedCatId, createdAt = 200L, updatedAt = 200L))
        noteDao.insertNote(NoteEntity(title = "B", body = "2", categoryId = usedCatId, createdAt = 201L, updatedAt = 201L))

        val rows = categoryDao.observeCategoriesWithCount().first().associateBy { it.id }
        assertEquals(0, rows[emptyCatId]?.noteCount)
        assertEquals(2, rows[usedCatId]?.noteCount)
    }

    @Test(expected = SQLiteConstraintException::class)
    fun db04a_asciiDuplicateRejectedByUniqueIndex() = runTest {
        categoryDao.insertCategory(CategoryEntity(name = "Work", createdAt = 100L))
        categoryDao.insertCategory(CategoryEntity(name = "work", createdAt = 101L))
    }

    @Test
    fun db04b_unicodeDuplicateRejectedByTransaction() = runTest {
        val firstId = categoryDao.insertCategoryIfUnique(name = "Café", createdAt = 100L)
        assertNotNull(firstId)

        val dupId = categoryDao.insertCategoryIfUnique(name = "café", createdAt = 101L)
        assertNull(dupId)

        val otherId = categoryDao.insertCategoryIfUnique(name = "Personal", createdAt = 102L)
        assertNotNull(otherId)

        val renameResult = categoryDao.renameCategoryIfUnique(id = otherId!!, newName = "CAFÉ")
        assertEquals(CategoryRenameResult.DUPLICATE, renameResult)
    }

    @Test
    fun db05_updatedAtChangesOnlyOnTitleOrBodyEdits() = runTest {
        val catId = categoryDao.insertCategory(CategoryEntity(name = "Ideas", createdAt = 100L))
        val noteId = noteDao.insertNote(
            NoteEntity(
                title = "Initial",
                body = "Draft",
                categoryId = null,
                isPinned = false,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )

        assertEquals(1, noteDao.updateNotePin(id = noteId, isPinned = true))
        val afterPin = noteDao.getNoteById(noteId)!!
        assertTrue(afterPin.isPinned)
        assertEquals(1_000L, afterPin.updatedAt)

        assertEquals(1, noteDao.updateNoteCategory(id = noteId, categoryId = catId))
        val afterCategory = noteDao.getNoteById(noteId)!!
        assertEquals(catId, afterCategory.categoryId)
        assertEquals(1_000L, afterCategory.updatedAt)

        assertEquals(
            1,
            noteDao.updateNoteContent(
                id = noteId,
                title = "Edited",
                body = "Draft v2",
                updatedAt = 2_500L,
            ),
        )
        val afterContent = noteDao.getNoteById(noteId)!!
        assertEquals("Edited", afterContent.title)
        assertEquals("Draft v2", afterContent.body)
        assertEquals(1_000L, afterContent.createdAt)
        assertEquals(2_500L, afterContent.updatedAt)
    }

    @Test
    fun db06_escapedLikeSearchAndCategoryFilters() = runTest {
        val catId = categoryDao.insertCategory(CategoryEntity(name = "Tech", createdAt = 100L))
        val percentId = noteDao.insertNote(NoteEntity(title = "100% done", body = "", categoryId = catId, createdAt = 1L, updatedAt = 10L))
        noteDao.insertNote(NoteEntity(title = "1000 done", body = "", categoryId = catId, createdAt = 2L, updatedAt = 20L))
        val underscoreId = noteDao.insertNote(NoteEntity(title = "foo_bar", body = "", categoryId = null, createdAt = 3L, updatedAt = 30L))
        noteDao.insertNote(NoteEntity(title = "fooxbar", body = "", categoryId = null, createdAt = 4L, updatedAt = 40L))
        val slashId = noteDao.insertNote(NoteEntity(title = """C:\notes""", body = "", categoryId = null, createdAt = 5L, updatedAt = 50L))

        val percentResults = noteDao.observeNotes(
            filterMode = NoteDao.FILTER_BY_CATEGORY,
            categoryId = catId,
            likePattern = """%100\%%""",
        ).first()
        assertEquals(listOf(percentId), percentResults.map { it.id })

        val underscoreResults = noteDao.observeNotes(
            filterMode = NoteDao.FILTER_UNCATEGORIZED,
            categoryId = null,
            likePattern = """%foo\_bar%""",
        ).first()
        assertEquals(listOf(underscoreId), underscoreResults.map { it.id })

        val slashResults = noteDao.observeNotes(
            filterMode = NoteDao.FILTER_ALL,
            categoryId = null,
            likePattern = """%C:\\notes%""",
        ).first()
        assertEquals(listOf(slashId), slashResults.map { it.id })
    }

    @Test
    fun db08_zeroRowUpdateNeverResurrectsDeletedNote() = runTest {
        val noteId = noteDao.insertNote(
            NoteEntity(title = "Temp", body = "Delete me", createdAt = 100L, updatedAt = 100L),
        )
        assertEquals(1, noteDao.deleteNoteById(noteId))

        assertEquals(0, noteDao.updateNoteContent(noteId, "Stale", "Write", 500L))
        assertEquals(0, noteDao.updateNotePin(noteId, true))
        assertEquals(0, noteDao.updateNoteCategory(noteId, null))
        assertNull(noteDao.getNoteById(noteId))
    }

    private fun readIndexNames(tableName: String): Set<String> {
        val names = mutableSetOf<String>()
        database.openHelper.readableDatabase.query("PRAGMA index_list(`$tableName`)").use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) {
                    names.add(cursor.getString(nameIdx))
                }
            }
        }
        return names
    }
}
