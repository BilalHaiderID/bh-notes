package com.bhnotes.app.ui.screens.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bhnotes.app.data.repository.CategoryRepository
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryDialogState(
    val editingCategory: CategoryWithCount? = null,
    val nameInput: String = "",
    val errorMessage: String? = null,
)

data class CategoryUiState(
    val isLoading: Boolean = true,
    val categories: List<CategoryWithCount> = emptyList(),
    val editorDialog: CategoryDialogState? = null,
    val pendingDeleteCategory: CategoryWithCount? = null,
)

class CategoryViewModel(
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    private val editorDialog = MutableStateFlow<CategoryDialogState?>(null)
    private val pendingDeleteCategory = MutableStateFlow<CategoryWithCount?>(null)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    val uiState: StateFlow<CategoryUiState> = combine(
        categoryRepository.observeCategoriesWithCount(),
        editorDialog,
        pendingDeleteCategory,
    ) { categories, dialog, deleteTarget ->
        CategoryUiState(
            isLoading = false,
            categories = categories,
            editorDialog = dialog,
            pendingDeleteCategory = deleteTarget,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CategoryUiState(),
    )

    fun onOpenCreateDialog() {
        editorDialog.value = CategoryDialogState()
    }

    fun onOpenRenameDialog(category: CategoryWithCount) {
        editorDialog.value = CategoryDialogState(
            editingCategory = category,
            nameInput = category.name,
        )
    }

    fun onDismissEditorDialog() {
        editorDialog.value = null
    }

    fun onNameInputChange(value: String) {
        val current = editorDialog.value ?: return
        editorDialog.value = current.copy(nameInput = value, errorMessage = null)
    }

    fun onConfirmEditorDialog() {
        val current = editorDialog.value ?: return
        viewModelScope.launch {
            val editing = current.editingCategory
            val result = if (editing == null) {
                categoryRepository.createCategory(current.nameInput)
            } else {
                categoryRepository.renameCategory(editing.id, current.nameInput)
            }
            when (result) {
                is AppResult.Success -> {
                    editorDialog.value = null
                    _messages.send(if (editing == null) "Category created" else "Category renamed")
                }

                is AppResult.Failure -> {
                    editorDialog.update { latest ->
                        latest?.copy(errorMessage = result.error.userMessage)
                    }
                }
            }
        }
    }

    fun onRequestDelete(category: CategoryWithCount) {
        pendingDeleteCategory.value = category
    }

    fun onDismissDelete() {
        pendingDeleteCategory.value = null
    }

    fun onConfirmDelete() {
        val target = pendingDeleteCategory.value ?: return
        pendingDeleteCategory.value = null
        viewModelScope.launch {
            when (val result = categoryRepository.deleteCategory(target.id)) {
                is AppResult.Success -> {
                    val message = if (target.noteCount > 0) {
                        "Category deleted. Notes moved to Uncategorized."
                    } else {
                        "Category deleted"
                    }
                    _messages.send(message)
                }

                is AppResult.Failure -> {
                    _messages.send(result.error.userMessage)
                }
            }
        }
    }

    companion object {
        fun factory(
            categoryRepository: CategoryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                CategoryViewModel(categoryRepository = categoryRepository) as T
        }
    }
}
