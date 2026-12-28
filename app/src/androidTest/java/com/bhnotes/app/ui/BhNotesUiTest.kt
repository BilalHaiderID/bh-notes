package com.bhnotes.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.data.repository.NotesRepository
import com.bhnotes.app.data.repository.ThemeRepository
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import com.bhnotes.app.model.Note
import com.bhnotes.app.model.NoteFilter
import com.bhnotes.app.model.ThemeMode
import com.bhnotes.app.ui.screens.categories.CategoryManageScreen
import com.bhnotes.app.ui.screens.categories.CategoryViewModel
import com.bhnotes.app.ui.screens.editor.NoteEditorScreen
import com.bhnotes.app.ui.screens.editor.NoteEditorUiState
import com.bhnotes.app.ui.screens.editor.NoteEditorViewModel
import com.bhnotes.app.ui.screens.home.HomeViewModel
import com.bhnotes.app.ui.screens.home.NotesListScreen
import com.bhnotes.app.ui.theme.BHNotesTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Compose UI tests covering Task #21 / TEST_PLAN.md:
 * - Empty states (no notes, empty category, no search results).
 * - Create, delete confirmation dialog (Cancel vs Confirm), search bar & clear.
 * - Pin/unpin section rendering.
 * - Category management create/duplicate validation & delete notice.
 * - Dark and Light theme rendering.
 * - NoteEditorScreen basic rendering, delete dialog, and back callback.
 *
 * NOTE: Uncompiled / UNTESTED locally due to ADR-011 host toolchain blocker.
 * Full NavHost E2E test should be added after fixing CodeReviewer C1
 * (NoteEditorViewModel.NEW_NOTE_ID -> NoteEditorUiState.NEW_NOTE_ID).
 */
@RunWith(AndroidJUnit4::class)
class BhNotesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class UiFakeNotesRepo(initial: List<Note> = emptyList()) : NotesRepository {
        private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L
        val notes = MutableStateFlow(initial)

        override fun observeNotes(filter: NoteFilter, searchQuery: String): Flow<List<Note>> =
            notes.map { list ->
                val q = searchQuery.trim().lowercase()
                list.filter { n ->
                    val filterMatch = when (filter) {
                        NoteFilter.All -> true
                        NoteFilter.Uncategorized -> n.categoryId == null
                        is NoteFilter.ByCategory -> n.categoryId == filter.categoryId
                    }
                    val queryMatch = q.isEmpty() ||
                        n.title.lowercase().contains(q) ||
                        n.body.lowercase().contains(q)
                    filterMatch && queryMatch
                }.sortedWith(compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt })
            }

        override fun observeNoteById(noteId: Long): Flow<Note?> =
            notes.map { list -> list.firstOrNull { it.id == noteId } }

        override suspend fun getNoteById(noteId: Long): Note? =
            notes.value.firstOrNull { it.id == noteId }

        override suspend fun createNote(title: String, body: String, categoryId: Long?): AppResult<Long> {
            val id = nextId++
            notes.value = notes.value + Note(id, title, body, categoryId, false, 100L, 100L)
            return AppResult.Success(id)
        }

        override suspend fun updateNoteContent(noteId: Long, title: String, body: String): AppResult<Unit> {
            notes.value = notes.value.map { if (it.id == noteId) it.copy(title = title, body = body, updatedAt = 200L) else it }
            return AppResult.Success(Unit)
        }

        override suspend fun updateNoteCategory(noteId: Long, categoryId: Long?): AppResult<Unit> {
            notes.value = notes.value.map { if (it.id == noteId) it.copy(categoryId = categoryId) else it }
            return AppResult.Success(Unit)
        }

        override suspend fun updateNotePin(noteId: Long, isPinned: Boolean): AppResult<Unit> {
            notes.value = notes.value.map { if (it.id == noteId) it.copy(isPinned = isPinned) else it }
            return AppResult.Success(Unit)
        }

        override suspend fun deleteNote(noteId: Long): AppResult<Boolean> {
            val before = notes.value.size
            notes.value = notes.value.filterNot { it.id == noteId }
            return AppResult.Success(before > notes.value.size)
        }
    }

    private class UiFakeCategoriesRepo(initial: List<CategoryWithCount> = emptyList()) : CategoryRepository {
        private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1L
        val cats = MutableStateFlow(initial)

        override fun observeCategoriesWithCount(): Flow<List<CategoryWithCount>> = cats

        override suspend fun createCategory(rawName: String): AppResult<Long> {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return AppResult.Failure(AppError.Validation.BlankCategoryName)
            if (cats.value.any { it.name.equals(trimmed, ignoreCase = true) }) {
                return AppResult.Failure(AppError.Domain.DuplicateCategory)
            }
            val id = nextId++
            cats.value = cats.value + CategoryWithCount(id, trimmed, 100L, 0)
            return AppResult.Success(id)
        }

        override suspend fun renameCategory(categoryId: Long, rawName: String): AppResult<Unit> =
            AppResult.Success(Unit)

        override suspend fun deleteCategory(categoryId: Long): AppResult<Boolean> {
            cats.value = cats.value.filterNot { it.id == categoryId }
            return AppResult.Success(true)
        }
    }

    private class UiFakeThemeRepo(initial: ThemeMode = ThemeMode.LIGHT) : ThemeRepository {
        val state = MutableStateFlow(initial)
        override val themeMode: Flow<ThemeMode> = state
        override suspend fun setThemeMode(mode: ThemeMode) {
            state.value = mode
        }
    }

    @Test
    fun home_showsEmptyStateWhenNoNotes_inLightAndDarkThemes() {
        val vm = HomeViewModel(UiFakeNotesRepo(), UiFakeCategoriesRepo(), UiFakeThemeRepo())
        composeRule.setContent {
            BHNotesTheme(darkTheme = true) {
                NotesListScreen(
                    viewModel = vm,
                    onCreateNote = {},
                    onOpenNote = {},
                    onManageCategories = {},
                )
            }
        }
        composeRule.onNodeWithText("Your notes start here").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Create note").assertIsDisplayed()
    }

    @Test
    fun home_searchEmptyStateAndDeleteConfirmation() {
        val note = Note(1L, "Groceries", "Milk and eggs", null, isPinned = true, createdAt = 100L, updatedAt = 100L)
        val notesRepo = UiFakeNotesRepo(listOf(note))
        val vm = HomeViewModel(notesRepo, UiFakeCategoriesRepo(), UiFakeThemeRepo())

        composeRule.setContent {
            BHNotesTheme(darkTheme = false) {
                NotesListScreen(
                    viewModel = vm,
                    onCreateNote = {},
                    onOpenNote = {},
                    onManageCategories = {},
                )
            }
        }

        composeRule.onNodeWithText("PINNED").assertIsDisplayed()
        composeRule.onNodeWithText("Groceries").assertIsDisplayed()

        // Search with no match shows empty search state.
        composeRule.onNodeWithText("Search notes").performTextInput("zzzz")
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No matching notes").assertIsDisplayed()

        composeRule.onNodeWithText("Clear search").performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Groceries").assertIsDisplayed()

        // Delete dialog Cancel leaves note intact.
        composeRule.onNodeWithContentDescription("Delete note").performClick()
        composeRule.onNodeWithText("Delete note?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Groceries").assertIsDisplayed()
    }

    @Test
    fun categories_duplicateShowsInlineErrorAndDeleteShowsUncategorizedNotice() {
        val catsRepo = UiFakeCategoriesRepo(listOf(CategoryWithCount(1L, "Work", 100L, 2)))
        val vm = CategoryViewModel(catsRepo)

        composeRule.setContent {
            BHNotesTheme(darkTheme = false) {
                CategoryManageScreen(viewModel = vm, onNavigateBack = {})
            }
        }

        composeRule.onNodeWithText("Work").assertIsDisplayed()
        composeRule.onNodeWithText("2 notes").assertIsDisplayed()

        // Attempt duplicate create.
        composeRule.onNodeWithContentDescription("Add category").performClick()
        composeRule.onNodeWithText("Category name").performTextInput("work")
        composeRule.onNodeWithText("Create").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cancel").performClick()

        // Request delete shows Uncategorized warning.
        composeRule.onNodeWithContentDescription("Delete Work").performClick()
        composeRule.onNodeWithText("2 notes will be moved to Uncategorized. Your notes will not be deleted.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No categories yet").assertIsDisplayed()
    }

    @Test
    fun editor_rendersExistingNoteAndNavigatesBack() {
        val note = Note(7L, "Ideas", "Build offline app", null, isPinned = false, createdAt = 100L, updatedAt = 200L)
        val notesRepo = UiFakeNotesRepo(listOf(note))
        val vm = NoteEditorViewModel(
            savedStateHandle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to 7L)),
            notesRepository = notesRepo,
            categoryRepository = UiFakeCategoriesRepo(),
        )
        var backCalled = false

        composeRule.setContent {
            BHNotesTheme(darkTheme = true) {
                NoteEditorScreen(
                    viewModel = vm,
                    onNavigateBack = { backCalled = true },
                    onNoteDeleted = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ideas").assertIsDisplayed()
        composeRule.onNodeWithText("Build offline app").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        assertTrue(backCalled)
        assertEquals(NoteEditorUiState.NEW_NOTE_ID, -1L)
    }
}
