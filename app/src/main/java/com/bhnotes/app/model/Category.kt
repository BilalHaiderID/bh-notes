package com.bhnotes.app.model

/**
 * Pure domain model representing a user-defined category.
 */
data class Category(
    val id: Long,
    val name: String,
    val createdAt: Long,
)

/**
 * Category paired with the live count of notes assigned to it.
 */
data class CategoryWithCount(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val noteCount: Int,
)
