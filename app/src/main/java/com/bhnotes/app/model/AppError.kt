package com.bhnotes.app.model

/**
 * Structured error hierarchy returned by validators and repositories.
 * Avoids swallowing exceptions or logging sensitive note content.
 */
sealed interface AppError {

    val userMessage: String

    sealed interface Validation : AppError {
        data object BlankNote : Validation {
            override val userMessage: String = "Note is empty"
        }

        data class TitleTooLarge(val maxBytes: Int) : Validation {
            override val userMessage: String = "Title is too long (max $maxBytes bytes)"
        }

        data class BodyTooLarge(val maxBytes: Int) : Validation {
            override val userMessage: String = "Note is too long to save safely"
        }

        data object BlankCategoryName : Validation {
            override val userMessage: String = "Category name cannot be empty"
        }

        data class CategoryNameTooLong(val maxChars: Int, val maxBytes: Int) : Validation {
            override val userMessage: String = "Category name is too long (max $maxChars characters)"
        }
    }

    sealed interface Domain : AppError {
        data object NoteNotFound : Domain {
            override val userMessage: String = "This note was deleted"
        }

        data object DuplicateCategory : Domain {
            override val userMessage: String = "A category with this name already exists"
        }

        data object CategoryNotFound : Domain {
            override val userMessage: String = "Category no longer exists"
        }

        data class StorageError(val errorType: String) : Domain {
            override val userMessage: String = "Could not save changes. Please try again."
        }
    }
}

/**
 * Lightweight typed result wrapper for repository calls.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}
