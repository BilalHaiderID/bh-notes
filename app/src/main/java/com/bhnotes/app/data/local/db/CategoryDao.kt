package com.bhnotes.app.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer
import java.util.Locale

/**
 * Projection returned by [CategoryDao.observeCategoriesWithCount].
 * Explicitly uses `COUNT(n.id)` so empty categories report `0`.
 */
data class CategoryWithCountRow(
    @ColumnInfo(name = "id")
    val id: Long,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "note_count")
    val noteCount: Int,
)

enum class CategoryRenameResult {
    SUCCESS,
    DUPLICATE,
    NOT_FOUND,
}

/**
 * Parameterized Room DAO for categories (DATABASE_SPEC.md v1.0).
 *
 * SQLite's built-in `COLLATE NOCASE` folds ASCII characters only.
 * [insertCategoryIfUnique] and [renameCategoryIfUnique] execute normalized
 * Unicode collision checks and writes inside a single Room `@Transaction`.
 */
@Dao
interface CategoryDao {

    @Query(
        """
        SELECT c.id, c.name, c.created_at, COUNT(n.id) AS note_count
        FROM categories c
        LEFT JOIN notes n ON n.category_id = c.id
        GROUP BY c.id
        ORDER BY c.name COLLATE NOCASE ASC
        """,
    )
    fun observeCategoriesWithCount(): Flow<List<CategoryWithCountRow>>

    @Query("SELECT * FROM categories ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategoryById(id: Long): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity): Int

    @Query("UPDATE categories SET name = :name WHERE id = :id")
    suspend fun renameCategoryById(id: Long, name: String): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategoryById(id: Long): Int

    /**
     * Atomically verifies Unicode-normalized case-insensitive uniqueness and inserts.
     * Returns the new category ID, or `null` if a duplicate exists.
     */
    @Transaction
    suspend fun insertCategoryIfUnique(name: String, createdAt: Long): Long? {
        val targetKey = normalizeCategoryKey(name)
        val hasDuplicate = getAllCategories().any { existing ->
            normalizeCategoryKey(existing.name) == targetKey
        }
        if (hasDuplicate) return null
        return insertCategory(
            CategoryEntity(
                name = name,
                createdAt = createdAt,
            ),
        )
    }

    /**
     * Atomically verifies Unicode-normalized case-insensitive uniqueness (excluding [id])
     * and updates the category name.
     */
    @Transaction
    suspend fun renameCategoryIfUnique(id: Long, newName: String): CategoryRenameResult {
        val existing = getCategoryById(id) ?: return CategoryRenameResult.NOT_FOUND
        val targetKey = normalizeCategoryKey(newName)
        val hasDuplicate = getAllCategories().any { other ->
            other.id != existing.id && normalizeCategoryKey(other.name) == targetKey
        }
        if (hasDuplicate) return CategoryRenameResult.DUPLICATE
        val updatedRows = renameCategoryById(id = id, name = newName)
        return if (updatedRows > 0) {
            CategoryRenameResult.SUCCESS
        } else {
            CategoryRenameResult.NOT_FOUND
        }
    }

    companion object {
        fun normalizeCategoryKey(name: String): String =
            Normalizer.normalize(name.trim(), Normalizer.Form.NFC)
                .lowercase(Locale.ROOT)
    }
}
