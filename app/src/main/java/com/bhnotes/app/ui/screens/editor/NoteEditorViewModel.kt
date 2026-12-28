package com.bhnotes.app.ui.screens.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.data.repository.NotesRepository
import com.bhnotes.app.data.util.TextValidators
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import com.bhnotes.app.model.SaveStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class EditorLifecycleState {
    NEW_UNSAVED,
    CREATING,
    SAVED,
    DELETING,
    DELETED,
}

sealed interface EditorEvent {
    data class ShowMessage(val message: String) : EditorEvent
    data object NavigateBack : EditorEvent
    data class NoteDeletedAndClose(val message: String) : EditorEvent
}

data class NoteEditorUiState(
    val isLoading: Boolean = true,
    val noteId: Long = NEW_NOTE_ID,
    val title: String = "",
    val body: String = "",
    val categoryId: Long? = null,
    val isPinned: Boolean = false,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    val saveStatus: SaveStatus = SaveStatus.Idle,
    val categories: List<CategoryWithCount> = emptyList(),
    val showDeleteDialog: Boolean = false,
    val showCategorySheet: Boolean = false,
    val quickCreateCategoryError: String? = null,
    val lifecycleState: EditorLifecycleState = EditorLifecycleState.NEW_UNSAVED,
) {
    val canDelete: Boolean
        get() = noteId != NEW_NOTE_ID &&
            lifecycleState != EditorLifecycleState.DELETING &&
            lifecycleState != EditorLifecycleState.DELETED

    val selectedCategoryName: String?
        get() = categories.firstOrNull { it.id == categoryId }?.name

    companion object {
        const val NEW_NOTE_ID = -1L
    }
}

class NoteEditorViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val notesRepository: NotesRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    private val saveMutex = Mutex()
    private var debounceJob: Job? = null
    private var observeNoteJob: Job? = null
    private var revision: Long = savedStateHandle.get<Long>(KEY_REVISION) ?: 0L
    private var lastPersistedRevision: Long =
        savedStateHandle.get<Long>(KEY_LAST_PERSISTED_REVISION) ?: 0L
    private var isClosing: Boolean = false
    private var initialLoadedNoteId: Long =
        savedStateHandle.get<Long>(KEY_NOTE_ID) ?: NoteEditorUiState.NEW_NOTE_ID

    private val _uiState = MutableStateFlow(
        NoteEditorUiState(
            isLoading = initialLoadedNoteId != NoteEditorUiState.NEW_NOTE_ID,
            noteId = initialLoadedNoteId,
            title = savedStateHandle.get<String>(KEY_TITLE).orEmpty(),
            body = savedStateHandle.get<String>(KEY_BODY).orEmpty(),
            categoryId = savedStateHandle.get<Long>(KEY_CATEGORY_ID)?.takeIf { it > 0L },
            isPinned = savedStateHandle.get<Boolean>(KEY_IS_PINNED) ?: false,
            lifecycleState = if (initialLoadedNoteId != NoteEditorUiState.NEW_NOTE_ID) {
                EditorLifecycleState.SAVED
            } else {
                EditorLifecycleState.NEW_UNSAVED
            },
        ),
    )
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    init {
        observeCategories()
        if (initialLoadedNoteId != NoteEditorUiState.NEW_NOTE_ID) {
            loadExistingNote(initialLoadedNoteId)
        }
    }

    private fun observeCategories() {
        viewModelScope.launch {
            categoryRepository.observeCategoriesWithCount().collect { list ->
                _uiState.update { state ->
                    val validCategoryId = state.categoryId?.takeIf { id ->
                        list.any { it.id == id }
                    }
                    if (state.categoryId != null && validCategoryId == null) {
                        savedStateHandle[KEY_CATEGORY_ID] = -1L
                    }
                    state.copy(
                        categories = list,
                        categoryId = validCategoryId,
                    )
                }
            }
        }
    }

    private fun loadExistingNote(noteId: Long) {
        viewModelScope.launch {
            val restoredFromProcessDeath = savedStateHandle.contains(KEY_TITLE) ||
                savedStateHandle.contains(KEY_BODY)

            val note = notesRepository.getNoteById(noteId)
            if (note == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        lifecycleState = EditorLifecycleState.DELETED,
                    )
                }
                _events.send(EditorEvent.NoteDeletedAndClose("This note was deleted"))
                return@launch
            }

            val hasUnsavedDraft = restoredFromProcessDeath && revision > lastPersistedRevision
            _uiState.update { state ->
                val title = if (hasUnsavedDraft) state.title else note.title
                val body = if (hasUnsavedDraft) state.body else note.body
                val categoryId = if (hasUnsavedDraft) state.categoryId else note.categoryId
                val isPinned = if (hasUnsavedDraft) state.isPinned else note.isPinned
                savedStateHandle[KEY_TITLE] = title
                savedStateHandle[KEY_BODY] = body
                savedStateHandle[KEY_CATEGORY_ID] = categoryId ?: -1L
                savedStateHandle[KEY_IS_PINNED] = isPinned
                state.copy(
                    isLoading = false,
                    noteId = note.id,
                    title = title,
                    body = body,
                    categoryId = categoryId,
                    isPinned = isPinned,
                    createdAt = note.createdAt,
                    updatedAt = note.updatedAt,
                    lifecycleState = EditorLifecycleState.SAVED,
                )
            }
            startObservingMetadata(noteId)
        }
    }

    private fun startObservingMetadata(noteId: Long) {
        observeNoteJob?.cancel()
        observeNoteJob = viewModelScope.launch {
            notesRepository.observeNoteById(noteId).collect { note ->
                if (note == null) {
                    if (_uiState.value.lifecycleState == EditorLifecycleState.SAVED) {
                        handleDeletedExternally()
                    }
                    return@collect
                }
                _uiState.update { state ->
                    if (state.lifecycleState == EditorLifecycleState.DELETING ||
                        state.lifecycleState == EditorLifecycleState.DELETED
                    ) {
                        state
                    } else {
                        state.copy(
                            createdAt = note.createdAt,
                            updatedAt = note.updatedAt,
                        )
                    }
                }
            }
        }
    }

    fun onTitleChange(newTitle: String) {
        if (isTerminalState()) return
        revision += 1L
        savedStateHandle[KEY_TITLE] = newTitle
        savedStateHandle[KEY_REVISION] = revision
        _uiState.update { it.copy(title = newTitle) }
        scheduleDebouncedSave()
    }

    fun onBodyChange(newBody: String) {
        if (isTerminalState()) return
        revision += 1L
        savedStateHandle[KEY_BODY] = newBody
        savedStateHandle[KEY_REVISION] = revision
        _uiState.update { it.copy(body = newBody) }
        scheduleDebouncedSave()
    }

    private fun scheduleDebouncedSave() {
        debounceJob?.cancel()
        val validationError = TextValidators.validateNoteContent(
            title = _uiState.value.title,
            body = _uiState.value.body,
        )
        if (validationError != null) {
            _uiState.update { it.copy(saveStatus = SaveStatus.Error(validationError.userMessage)) }
            return
        }
        debounceJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            persistCurrentDraft()
        }
    }

    fun onFlushNow() {
        debounceJob?.cancel()
        viewModelScope.launch {
            withContext(NonCancellable) {
                persistCurrentDraft()
            }
        }
    }

    fun onBackPressed() {
        if (isClosing) return
        isClosing = true
        debounceJob?.cancel()
        viewModelScope.launch {
            withContext(NonCancellable) {
                persistCurrentDraft()
            }
            _events.send(EditorEvent.NavigateBack)
        }
    }

    private suspend fun persistCurrentDraft() {
        saveMutex.withLock {
            val snapshot = _uiState.value
            when (snapshot.lifecycleState) {
                EditorLifecycleState.DELETING,
                EditorLifecycleState.DELETED,
                -> return

                EditorLifecycleState.NEW_UNSAVED -> {
                    if (TextValidators.isBlankNote(snapshot.title, snapshot.body)) {
                        _uiState.update { it.copy(saveStatus = SaveStatus.Idle) }
                        return
                    }
                    val targetRevision = revision
                    _uiState.update {
                        it.copy(
                            lifecycleState = EditorLifecycleState.CREATING,
                            saveStatus = SaveStatus.Saving,
                        )
                    }
                    when (
                        val result = notesRepository.createNote(
                            title = snapshot.title,
                            body = snapshot.body,
                            categoryId = snapshot.categoryId,
                        )
                    ) {
                        is AppResult.Success -> {
                            val newId = result.data
                            lastPersistedRevision = targetRevision
                            savedStateHandle[KEY_LAST_PERSISTED_REVISION] = lastPersistedRevision
                            savedStateHandle[KEY_NOTE_ID] = newId
                            _uiState.update {
                                it.copy(
                                    noteId = newId,
                                    lifecycleState = EditorLifecycleState.SAVED,
                                    saveStatus = SaveStatus.Saved,
                                )
                            }
                            // Sync any pin/category changes made before or during initial create.
                            val latest = _uiState.value
                            if (latest.isPinned) {
                                when (val pinRes = notesRepository.updateNotePin(newId, true)) {
                                    is AppResult.Success -> Unit
                                    is AppResult.Failure -> {
                                        if (pinRes.error is AppError.Domain.NoteNotFound) {
                                            handleDeletedExternally()
                                            return@withLock
                                        }
                                        _uiState.update { it.copy(isPinned = false) }
                                        savedStateHandle[KEY_IS_PINNED] = false
                                        _events.send(EditorEvent.ShowMessage(pinRes.error.userMessage))
                                    }
                                }
                            }
                            if (latest.categoryId != snapshot.categoryId) {
                                when (
                                    val catRes = notesRepository.updateNoteCategory(
                                        noteId = newId,
                                        categoryId = latest.categoryId,
                                    )
                                ) {
                                    is AppResult.Success -> Unit
                                    is AppResult.Failure -> {
                                        if (catRes.error is AppError.Domain.NoteNotFound) {
                                            handleDeletedExternally()
                                            return@withLock
                                        }
                                        _uiState.update { it.copy(categoryId = snapshot.categoryId) }
                                        savedStateHandle[KEY_CATEGORY_ID] = snapshot.categoryId ?: -1L
                                        _events.send(EditorEvent.ShowMessage(catRes.error.userMessage))
                                    }
                                }
                            }
                            startObservingMetadata(newId)
                        }

                        is AppResult.Failure -> {
                            _uiState.update {
                                it.copy(
                                    lifecycleState = EditorLifecycleState.NEW_UNSAVED,
                                    saveStatus = SaveStatus.Error(result.error.userMessage),
                                )
                            }
                        }
                    }
                }

                EditorLifecycleState.CREATING,
                EditorLifecycleState.SAVED,
                -> {
                    if (revision <= lastPersistedRevision || snapshot.noteId == NoteEditorUiState.NEW_NOTE_ID) {
                        return
                    }
                    val targetRevision = revision
                    _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
                    when (
                        val result = notesRepository.updateNoteContent(
                            noteId = snapshot.noteId,
                            title = snapshot.title,
                            body = snapshot.body,
                        )
                    ) {
                        is AppResult.Success -> {
                            lastPersistedRevision = targetRevision
                            savedStateHandle[KEY_LAST_PERSISTED_REVISION] = lastPersistedRevision
                            _uiState.update { it.copy(saveStatus = SaveStatus.Saved) }
                        }

                        is AppResult.Failure -> {
                            if (result.error is AppError.Domain.NoteNotFound) {
                                handleDeletedExternally()
                            } else {
                                _uiState.update {
                                    it.copy(saveStatus = SaveStatus.Error(result.error.userMessage))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun onTogglePin() {
        if (isTerminalState()) return
        val newPinned = !_uiState.value.isPinned
        savedStateHandle[KEY_IS_PINNED] = newPinned
        _uiState.update { it.copy(isPinned = newPinned) }

        val currentNoteId = _uiState.value.noteId
        if (currentNoteId != NoteEditorUiState.NEW_NOTE_ID) {
            viewModelScope.launch {
                saveMutex.withLock {
                    if (isTerminalState()) return@withLock
                    when (val result = notesRepository.updateNotePin(currentNoteId, newPinned)) {
                        is AppResult.Success -> Unit
                        is AppResult.Failure -> {
                            if (result.error is AppError.Domain.NoteNotFound) {
                                handleDeletedExternally()
                            } else {
                                _uiState.update { it.copy(isPinned = !newPinned) }
                                savedStateHandle[KEY_IS_PINNED] = !newPinned
                                _events.send(EditorEvent.ShowMessage(result.error.userMessage))
                            }
                        }
                    }
                }
            }
        }
    }

    fun onOpenCategorySheet() {
        if (isTerminalState()) return
        _uiState.update { it.copy(showCategorySheet = true, quickCreateCategoryError = null) }
    }

    fun onDismissCategorySheet() {
        _uiState.update { it.copy(showCategorySheet = false, quickCreateCategoryError = null) }
    }

    fun onClearQuickCreateError() {
        _uiState.update { it.copy(quickCreateCategoryError = null) }
    }

    fun onSelectCategory(categoryId: Long?) {
        if (isTerminalState()) return
        val previousCategoryId = _uiState.value.categoryId
        savedStateHandle[KEY_CATEGORY_ID] = categoryId ?: -1L
        _uiState.update { it.copy(categoryId = categoryId, showCategorySheet = false) }

        val currentNoteId = _uiState.value.noteId
        if (currentNoteId != NoteEditorUiState.NEW_NOTE_ID) {
            viewModelScope.launch {
                saveMutex.withLock {
                    if (isTerminalState()) return@withLock
                    when (val result = notesRepository.updateNoteCategory(currentNoteId, categoryId)) {
                        is AppResult.Success -> Unit
                        is AppResult.Failure -> {
                            if (result.error is AppError.Domain.NoteNotFound) {
                                handleDeletedExternally()
                            } else {
                                _uiState.update { it.copy(categoryId = previousCategoryId) }
                                savedStateHandle[KEY_CATEGORY_ID] = previousCategoryId ?: -1L
                                _events.send(EditorEvent.ShowMessage(result.error.userMessage))
                            }
                        }
                    }
                }
            }
        }
    }

    fun onQuickCreateCategory(rawName: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            when (val result = categoryRepository.createCategory(rawName)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(quickCreateCategoryError = null) }
                    onSuccess()
                    onSelectCategory(result.data)
                }

                is AppResult.Failure -> {
                    _uiState.update { it.copy(quickCreateCategoryError = result.error.userMessage) }
                }
            }
        }
    }

    fun onRequestDelete() {
        if (!_uiState.value.canDelete) return
        _uiState.update { it.copy(showDeleteDialog = true) }
    }

    fun onDismissDelete() {
        _uiState.update { it.copy(showDeleteDialog = false) }
    }

    fun onConfirmDelete() {
        _uiState.update {
            it.copy(
                showDeleteDialog = false,
                lifecycleState = EditorLifecycleState.DELETING,
            )
        }
        debounceJob?.cancel()
        observeNoteJob?.cancel()

        viewModelScope.launch {
            withContext(NonCancellable) {
                saveMutex.withLock {
                    val targetId = _uiState.value.noteId
                    if (targetId != NoteEditorUiState.NEW_NOTE_ID) {
                        notesRepository.deleteNote(targetId)
                    }
                    _uiState.update {
                        it.copy(
                            lifecycleState = EditorLifecycleState.DELETED,
                            saveStatus = SaveStatus.Idle,
                        )
                    }
                }
            }
            _events.send(EditorEvent.NoteDeletedAndClose("Note deleted"))
        }
    }

    private suspend fun handleDeletedExternally() {
        debounceJob?.cancel()
        observeNoteJob?.cancel()
        _uiState.update {
            it.copy(
                lifecycleState = EditorLifecycleState.DELETED,
                saveStatus = SaveStatus.Idle,
            )
        }
        _events.send(EditorEvent.NoteDeletedAndClose("This note was deleted"))
    }

    private fun isTerminalState(): Boolean {
        val state = _uiState.value.lifecycleState
        return state == EditorLifecycleState.DELETING || state == EditorLifecycleState.DELETED
    }

    companion object {
        const val ARG_NOTE_ID = "noteId"
        private const val KEY_NOTE_ID = "noteId"
        private const val KEY_TITLE = "draft_title"
        private const val KEY_BODY = "draft_body"
        private const val KEY_CATEGORY_ID = "draft_category_id"
        private const val KEY_IS_PINNED = "draft_is_pinned"
        private const val KEY_REVISION = "draft_revision"
        private const val KEY_LAST_PERSISTED_REVISION = "draft_last_persisted_revision"
        private const val AUTOSAVE_DEBOUNCE_MS = 500L

        fun factory(
            notesRepository: NotesRepository,
            categoryRepository: CategoryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>,
                extras: CreationExtras,
            ): T = NoteEditorViewModel(
                savedStateHandle = extras.createSavedStateHandle(),
                notesRepository = notesRepository,
                categoryRepository = categoryRepository,
            ) as T
        }
    }
}
