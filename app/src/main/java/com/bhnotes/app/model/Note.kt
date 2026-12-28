package com.bhnotes.app.model

/**
 * Pure domain model representing a note in BH Notes.
 *
 * Timestamps are UTC epoch milliseconds ([createdAt] immutable,
 * [updatedAt] bumped ONLY on title/body content edits per ADR-003).
 */
data class Note(
    val id: Long,
    val title: String,
    val body: String,
    val categoryId: Long?,
    val isPinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)
