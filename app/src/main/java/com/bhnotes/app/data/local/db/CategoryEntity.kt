package com.bhnotes.app.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity for note categories (DATABASE_SPEC.md v1.0).
 *
 * NOTE: Room does not accept `collate` inside @Index; `ColumnInfo.NOCASE`
 * is placed directly on [name] to enforce ASCII case-insensitive uniqueness
 * at the SQLite index level. Unicode case-folding uniqueness is enforced
 * transactionally inside [CategoryDao].
 */
@Entity(
    tableName = "categories",
    indices = [
        Index(
            name = "idx_categories_name_nocase",
            value = ["name"],
            unique = true,
        ),
    ],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
