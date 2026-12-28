package com.bhnotes.app.model

/**
 * Explicit persistence status displayed by the editor's SaveStatusBadge.
 */
sealed interface SaveStatus {
    data object Idle : SaveStatus
    data object Saving : SaveStatus
    data object Saved : SaveStatus
    data class Error(val message: String) : SaveStatus
}
