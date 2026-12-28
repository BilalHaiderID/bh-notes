package com.bhnotes.app.ui

import androidx.lifecycle.SavedStateHandle
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.data.repository.NotesRepository
import com.bhnotes.app.data.repository.ThemeRepository
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import com.bhnotes.app.model.Note
import com.bhnotes.app.model.NoteFilter
import com.bhnotes.app.model.SaveStatus
import com.bhnotes.app.model.ThemeMode
import com.bhnotes.app.ui.screens.categories.CategoryViewModel
import com.bhnotes.app.ui.screens.editor.EditorEvent
import com.bhnotes.app.ui.screens.editor.EditorLifecycleState
import com.bhnotes.app.ui.screens.editor.NoteEditorUiState
import com.bhnotes.app.ui.screens.editor.NoteEditorViewModel
import com.bhnotes.app.ui.screens.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM ViewModel integration tests covering Task #21 / TEST_PLAN.md:
 * - FT-01/FT-02/FT-03: Create, blank discard, edit, delete, reopen notes.
 * - FT-04: Debounced search (220ms) and category filtering + auto-reset on delete.
 * - FT-05: Pin/unpin ordering without bumping updatedAt.
 * - FT-06: Duplicate category validation (Unicode/ASCII) and category delete.
 * - FT-07: Theme switching persistence.
 * - FT-08: Debounced autosave (500ms), lifecycle flush, delete-during-debounce.
 * - DB-08: External deletion (NoteNotFound) stale-editor handling.
 *
 * NOTE: Uncompiled / UNTESTED locally due to ADR-011 host toolchain blocker.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- Fakes ---

    private class FakeNotesRepository : NotesRepository {
        private var nextId = 1L
        private var now = 1_000L
        val store = MutableStateFlow<List<Note>>(emptyList())
        var createCalls = 0
        var updateContentCalls = 0
        var deleteCalls = 0

        override fun observeNotes(filter: NoteFilter, searchQuery: String): Flow<List<Note>> =
            store.map { list ->
                val trimmed = searchQuery.trim().lowercase()
                list.filter { note ->
                    val filterOk = when (filter) {
                        NoteFilter.All -> true
                        NoteFilter.Uncategorized -> note.categoryId == null
                        is NoteFilter.ByCategory -> note.categoryId == filter.categoryId
                    }
                    val queryOk = trimmed.isEmpty() ||
                        note.title.lowercase().contains(trimmed) ||
                        note.body.lowercase().contains(trimmed)
                    filterOk && queryOk
                }.sortedWith(compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt })
            }

        override fun observeNoteById(noteId: Long): Flow<Note?> =
            store.map { list -> list.firstOrNull { it.id == noteId } }

        override suspend fun getNoteById(noteId: Long): Note? =
            store.value.firstOrNull { it.id == noteId }

        override suspend fun createNote(
            title: String,
            body: String,
            categoryId: Long?,
        ): AppResult<Long> {
            createCalls++
            val ts = ++now
            val id = nextId++
            store.value = store.value + Note(
                id = id,
                title = title,
                body = body,
                categoryId = categoryId,
                isPinned = false,
                createdAt = ts,
                updatedAt = ts,
            )
            return AppResult.Success(id)
        }

        override suspend fun updateNoteContent(
            noteId: Long,
            title: String,
            body: String,
        ): AppResult<Unit> {
            updateContentCalls++
            val existing = store.value.firstOrNull { it.id == noteId }
                ?: return AppResult.Failure(AppError.Domain.NoteNotFound)
            if (existing.title == title && existing.body == body) return AppResult.Success(Unit)
            val ts = ++now
            store.value = store.value.map {
                if (it.id == noteId) it.copy(title = title, body = body, updatedAt = ts) else it
            }
            return AppResult.Success(Unit)
        }

        override suspend fun updateNoteCategory(
            noteId: Long,
            categoryId: Long?,
        ): AppResult<Unit> {
            val existing = store.value.firstOrNull { it.id == noteId }
                ?: return AppResult.Failure(AppError.Domain.NoteNotFound)
            store.value = store.value.map {
                if (it.id == existing.id) it.copy(categoryId = categoryId) else it
            }
            return AppResult.Success(Unit)
        }

        override suspend fun updateNotePin(
            noteId: Long,
            isPinned: Boolean,
        ): AppResult<Unit> {
            val existing = store.value.firstOrNull { it.id == noteId }
                ?: return AppResult.Failure(AppError.Domain.NoteNotFound)
            store.value = store.value.map {
                if (it.id == existing.id) it.copy(isPinned = isPinned) else it
            }
            return AppResult.Success(Unit)
        }

        override suspend fun deleteNote(noteId: Long): AppResult<Boolean> {
            deleteCalls++
            val before = store.value.size
            store.value = store.value.filterNot { it.id == noteId }
            return AppResult.Success(before > store.value.size)
        }
    }

    private class FakeCategoryRepository : CategoryRepository {
        private var nextId = 1L
        val store = MutableStateFlow<List<CategoryWithCount>>(emptyList())

        override fun observeCategoriesWithCount(): Flow<List<CategoryWithCount>> = store

        override suspend fun createCategory(rawName: String): AppResult<Long> {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return AppResult.Failure(AppError.Validation.BlankCategoryName)
            if (trimmed.length > 50) {
                return AppResult.Failure(
                    AppError.Validation.CategoryNameTooLong(maxChars = 50, maxBytes = 200),
                )
            }
            if (store.value.any { it.name.equals(trimmed, ignoreCase = true) }) {
                return AppResult.Failure(AppError.Domain.DuplicateCategory)
            }
            val id = nextId++
            store.value = store.value + CategoryWithCount(id, trimmed, 1_000L, 0)
            return AppResult.Success(id)
        }

        override suspend fun renameCategory(categoryId: Long, rawName: String): AppResult<Unit> {
            val trimmed = rawName.trim()
            if (trimmed.isEmpty()) return AppResult.Failure(AppError.Validation.BlankCategoryName)
            if (store.value.none { it.id == categoryId }) {
                return AppResult.Failure(AppError.Domain.CategoryNotFound)
            }
            if (store.value.any { it.id != categoryId && it.name.equals(trimmed, ignoreCase = true) }) {
                return AppResult.Failure(AppError.Domain.DuplicateCategory)
            }
            store.value = store.value.map {
                if (it.id == categoryId) it.copy(name = trimmed) else it
            }
            return AppResult.Success(Unit)
        }

        override suspend fun deleteCategory(categoryId: Long): AppResult<Boolean> {
            val before = store.value.size
            store.value = store.value.filterNot { it.id == categoryId }
            return AppResult.Success(before > store.value.size)
        }
    }

    private class FakeThemeRepository : ThemeRepository {
        private val state = MutableStateFlow(ThemeMode.SYSTEM)
        override val themeMode: Flow<ThemeMode> = state
        override suspend fun setThemeMode(mode: ThemeMode) {
            state.value = mode
        }
    }

    private fun TestScope.collectUiState(vm: HomeViewModel) = backgroundScope.launch {
        vm.uiState.collect {}
    }

    // --- FT-01 / FT-08: Create, blank discard, debounced autosave, flush ---

    @Test
    fun editor_blankNoteDoesNotInsertOnBack() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val handle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to NoteEditorUiState.NEW_NOTE_ID))
        val vm = NoteEditorViewModel(handle, notesRepo, catsRepo)

        val events = mutableListOf<EditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { events.add(it) }
        }

        vm.onTitleChange("   ")
        vm.onBodyChange("\n\t")
        vm.onBackPressed()
        advanceUntilIdle()

        assertEquals(0, notesRepo.createCalls)
        assertTrue("Expected NavigateBack in $events", events.contains(EditorEvent.NavigateBack))
        job.cancel()
    }

    @Test
    fun editor_debouncedAutosavePersistsAfter500ms() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val handle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to NoteEditorUiState.NEW_NOTE_ID))
        val vm = NoteEditorViewModel(handle, notesRepo, catsRepo)

        vm.onTitleChange("Shopping")
        vm.onBodyChange("Milk")
        advanceTimeBy(400L)
        runCurrent()
        assertEquals(0, notesRepo.createCalls)

        advanceTimeBy(150L)
        advanceUntilIdle()
        assertEquals(1, notesRepo.createCalls)
        assertEquals(SaveStatus.Saved, vm.uiState.value.saveStatus)
        assertEquals(EditorLifecycleState.SAVED, vm.uiState.value.lifecycleState)
    }

    @Test
    fun editor_flushNowSavesImmediatelyBeforeDebounce() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val handle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to NoteEditorUiState.NEW_NOTE_ID))
        val vm = NoteEditorViewModel(handle, notesRepo, catsRepo)

        vm.onTitleChange("Urgent")
        vm.onFlushNow()
        advanceUntilIdle()

        assertEquals(1, notesRepo.createCalls)
        assertEquals("Urgent", notesRepo.store.value.first().title)
    }

    // --- FT-02 / DB-08: Reopen, edit, external delete (NoteNotFound) ---

    @Test
    fun editor_staleUpdateAfterExternalDeleteNeverResurrects() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val id = (notesRepo.createNote("Original", "Body") as AppResult.Success).data

        val handle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to id))
        val vm = NoteEditorViewModel(handle, notesRepo, catsRepo)
        advanceUntilIdle()

        val events = mutableListOf<EditorEvent>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { events.add(it) }
        }

        // Delete externally before user flushes edit.
        notesRepo.deleteNote(id)
        vm.onBodyChange("Stale edit")
        vm.onFlushNow()
        advanceUntilIdle()

        assertEquals(1, notesRepo.createCalls)
        assertNull(notesRepo.getNoteById(id))
        assertEquals(EditorLifecycleState.DELETED, vm.uiState.value.lifecycleState)
        assertTrue("Expected NoteDeletedAndClose in $events", events.any { it is EditorEvent.NoteDeletedAndClose })
        job.cancel()
    }

    // --- FT-03 / DB-09: Delete during debounce ---

    @Test
    fun editor_deleteDuringDebounceCancelsPendingWrite() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val id = (notesRepo.createNote("Note", "v1") as AppResult.Success).data

        val handle = SavedStateHandle(mapOf(NoteEditorViewModel.ARG_NOTE_ID to id))
        val vm = NoteEditorViewModel(handle, notesRepo, catsRepo)
        advanceUntilIdle()

        val callsBefore = notesRepo.updateContentCalls
        vm.onBodyChange("v2 unsaved")
        vm.onConfirmDelete()
        advanceTimeBy(1_000L)
        advanceUntilIdle()

        assertEquals(callsBefore, notesRepo.updateContentCalls)
        assertEquals(0, notesRepo.store.value.size)
        assertEquals(EditorLifecycleState.DELETED, vm.uiState.value.lifecycleState)
    }

    // --- FT-04 / FT-05 / FT-07: Home search, category filter reset, pin & theme ---

    @Test
    fun home_searchPinFilterResetAndThemeSwitch() = runTest(testDispatcher) {
        val notesRepo = FakeNotesRepository()
        val catsRepo = FakeCategoryRepository()
        val themeRepo = FakeThemeRepository()

        val workId = (catsRepo.createCategory("Work") as AppResult.Success).data
        val n1 = (notesRepo.createNote("Alpha", "First", workId) as AppResult.Success).data
        val n2 = (notesRepo.createNote("Beta", "Second", null) as AppResult.Success).data

        val vm = HomeViewModel(notesRepo, catsRepo, themeRepo)
        val collector = collectUiState(vm)
        advanceUntilIdle()

        // Pin older note n1 -> floats to pinnedNotes, updatedAt unchanged.
        val originalUpdatedAt = notesRepo.getNoteById(n1)!!.updatedAt
        vm.onTogglePin(notesRepo.getNoteById(n1)!!)
        advanceUntilIdle()
        assertEquals(listOf(n1), vm.uiState.value.pinnedNotes.map { it.id })
        assertEquals(listOf(n2), vm.uiState.value.otherNotes.map { it.id })
        assertEquals(originalUpdatedAt, notesRepo.getNoteById(n1)!!.updatedAt)

        // Filter by Work category, then delete Work -> resets cleanly to All.
        vm.onSelectFilter(NoteFilter.ByCategory(workId))
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.totalNoteCount)

        catsRepo.deleteCategory(workId)
        advanceUntilIdle()
        assertEquals(NoteFilter.All, vm.uiState.value.selectedFilter)

        // Debounced search filters after 220ms.
        vm.onSearchQueryChange("Beta")
        advanceTimeBy(250L)
        advanceUntilIdle()
        assertEquals(listOf(n2), vm.uiState.value.otherNotes.map { it.id })

        // Theme switch updates repository and UI state.
        vm.onSelectThemeMode(ThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(ThemeMode.DARK, themeRepo.themeMode.first())
        assertEquals(ThemeMode.DARK, vm.uiState.value.themeMode)

        collector.cancel()
    }

    // --- FT-06: Category duplicate validation ---

    @Test
    fun categoryViewModel_rejectsDuplicateAndAllowsCreate() = runTest(testDispatcher) {
        val catsRepo = FakeCategoryRepository()
        val vm = CategoryViewModel(catsRepo)
        val collector = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onOpenCreateDialog()
        vm.onNameInputChange("Work")
        vm.onConfirmEditorDialog()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.categories.size)
        assertNull(vm.uiState.value.editorDialog)

        vm.onOpenCreateDialog()
        vm.onNameInputChange("work")
        vm.onConfirmEditorDialog()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.categories.size)
        assertTrue(vm.uiState.value.editorDialog?.errorMessage != null)

        collector.cancel()
    }
}
