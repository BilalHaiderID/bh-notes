package com.bhnotes.app.model

/**
 * Active category filter applied on the home notes feed.
 */
sealed interface NoteFilter {
    data object All : NoteFilter
    data object Uncategorized : NoteFilter
    data class ByCategory(val categoryId: Long) : NoteFilter
}
