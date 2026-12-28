package com.bhnotes.app.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for notes (DATABASE_SPEC.md v1.0).
 *
 * - Deleting a category sets `category_id = NULL` (*Uncategorized*) via
 *   `ForeignKey.SET_NULL` without altering `updated_at`.
 * - `idx_notes_pin_updated` backs the default feed ordering.
 * - `idx_notes_category_pin_updated` backs both FK lookups on `category_id`
 *   and category-filtered feed ordering.
 */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(
            name = "idx_notes_pin_updated",
            value = ["is_pinned", "updated_at"],
            orders = [Index.Order.DESC, Index.Order.DESC],
        ),
        Index(
            name = "idx_notes_category_pin_updated",
            value = ["category_id", "is_pinned", "updated_at"],
            orders = [Index.Order.ASC, Index.Order.DESC, Index.Order.DESC],
        ),
    ],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "title", defaultValue = "")
    val title: String = "",

    @ColumnInfo(name = "body", defaultValue = "")
    val body: String = "",

    @ColumnInfo(name = "category_id")
    val categoryId: Long? = null,

    @ColumnInfo(name = "is_pinned", defaultValue = "0")
    val isPinned: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
