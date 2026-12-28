package com.bhnotes.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.data.repository.NotesRepository
import com.bhnotes.app.data.repository.ThemeRepository
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import com.bhnotes.app.model.Note
import com.bhnotes.app.model.NoteFilter
import com.bhnotes.app.model.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val selectedFilter: NoteFilter = NoteFilter.All,
    val categories: List<CategoryWithCount> = emptyList(),
    val pinnedNotes: List<Note> = emptyList(),
    val otherNotes: List<Note> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val pendingDeleteNote: Note? = null,
    val showThemeDialog: Boolean = false,
) {
    val categoryNamesById: Map<Long, String>
        get() = categories.associate { it.id to it.name }

    val totalNoteCount: Int
        get() = pinnedNotes.size + otherNotes.size
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val notesRepository: NotesRepository,
    private val categoryRepository: CategoryRepository,
    private val themeRepository: ThemeRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedFilter = MutableStateFlow<NoteFilter>(NoteFilter.All)
    private val pendingDeleteNote = MutableStateFlow<Note?>(null)
    private val showThemeDialog = MutableStateFlow(false)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val categoriesFlow: Flow<List<CategoryWithCount>> =
        categoryRepository.observeCategoriesWithCount()
            .onEach { list ->
                val current = selectedFilter.value
                if (current is NoteFilter.ByCategory && list.none { it.id == current.categoryId }) {
                    selectedFilter.value = NoteFilter.All
                }
            }

    private val notesFlow: Flow<List<Note>> =
        combine(
            selectedFilter,
            searchQuery
                .debounce { query -> if (query.isEmpty()) 0L else SEARCH_DEBOUNCE_MS }
                .distinctUntilChanged(),
        ) { filter, query -> filter to query }
            .flatMapLatest { (filter, query) ->
                notesRepository.observeNotes(filter = filter, searchQuery = query)
            }

    private data class FeedData(
        val notes: List<Note>,
        val categories: List<CategoryWithCount>,
        val filter: NoteFilter,
        val query: String,
    )

    private val feedDataFlow: Flow<FeedData> = combine(
        notesFlow,
        categoriesFlow,
        selectedFilter,
        searchQuery,
    ) { notes, categories, filter, query ->
        FeedData(notes = notes, categories = categories, filter = filter, query = query)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        feedDataFlow,
        themeRepository.themeMode,
        pendingDeleteNote,
        showThemeDialog,
    ) { feed, theme, deleteTarget, themeDialogVisible ->
        val (pinned, others) = feed.notes.partition { it.isPinned }
        HomeUiState(
            isLoading = false,
            searchQuery = feed.query,
            selectedFilter = feed.filter,
            categories = feed.categories,
            pinnedNotes = pinned,
            otherNotes = others,
            themeMode = theme,
            pendingDeleteNote = deleteTarget,
            showThemeDialog = themeDialogVisible,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onClearSearch() {
        searchQuery.value = ""
    }

    fun onSelectFilter(filter: NoteFilter) {
        selectedFilter.value = filter
    }

    fun onTogglePin(note: Note) {
        viewModelScope.launch {
            when (val result = notesRepository.updateNotePin(note.id, !note.isPinned)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> _messages.send(result.error.userMessage)
            }
        }
    }

    fun onRequestDelete(note: Note) {
        pendingDeleteNote.value = note
    }

    fun onDismissDelete() {
        pendingDeleteNote.value = null
    }

    fun onConfirmDelete() {
        val target = pendingDeleteNote.value ?: return
        pendingDeleteNote.value = null
        viewModelScope.launch {
            when (val result = notesRepository.deleteNote(target.id)) {
                is AppResult.Success -> {
                    _messages.send(if (result.data) "Note deleted" else "This note was already deleted")
                }
                is AppResult.Failure -> _messages.send(result.error.userMessage)
            }
        }
    }

    fun onOpenThemeDialog() {
        showThemeDialog.value = true
    }

    fun onDismissThemeDialog() {
        showThemeDialog.value = false
    }

    fun onSelectThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themeRepository.setThemeMode(mode)
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 220L

        fun factory(
            notesRepository: NotesRepository,
            categoryRepository: CategoryRepository,
            themeRepository: ThemeRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(
                    notesRepository = notesRepository,
                    categoryRepository = categoryRepository,
                    themeRepository = themeRepository,
                ) as T
        }
    }
}
