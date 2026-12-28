package com.bhnotes.app.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.bhnotes.app.data.local.db.CategoryDao
import com.bhnotes.app.data.local.db.CategoryRenameResult
import com.bhnotes.app.data.local.db.CategoryWithCountRow
import com.bhnotes.app.data.util.Clock
import com.bhnotes.app.data.util.TextValidators
import com.bhnotes.app.model.AppError
import com.bhnotes.app.model.AppResult
import com.bhnotes.app.model.CategoryWithCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Repository contract for managing note categories with live note counts.
 */
interface CategoryRepository {
    fun observeCategoriesWithCount(): Flow<List<CategoryWithCount>>
    suspend fun createCategory(rawName: String): AppResult<Long>
    suspend fun renameCategory(categoryId: Long, rawName: String): AppResult<Unit>
    suspend fun deleteCategory(categoryId: Long): AppResult<Boolean>
}

/**
 * Serializes Unicode-safe duplicate checks and writes via repository `Mutex`
 * paired with `@Transaction` DAO methods (DATABASE_SPEC.md v1.0).
 */
class CategoryRepositoryImpl(
    private val categoryDao: CategoryDao,
    private val clock: Clock,
) : CategoryRepository {

    private val mutex = Mutex()

    override fun observeCategoriesWithCount(): Flow<List<CategoryWithCount>> =
        categoryDao.observeCategoriesWithCount()
            .map { rows -> rows.map(CategoryWithCountRow::toDomain) }

    override suspend fun createCategory(rawName: String): AppResult<Long> {
        val (trimmed, validationError) = TextValidators.validateCategoryName(rawName)
        if (validationError != null || trimmed == null) {
            return AppResult.Failure(validationError ?: AppError.Validation.BlankCategoryName)
        }
        return mutex.withLock {
            try {
                val insertedId = categoryDao.insertCategoryIfUnique(
                    name = trimmed,
                    createdAt = clock.nowMillis(),
                )
                if (insertedId == null) {
                    AppResult.Failure(AppError.Domain.DuplicateCategory)
                } else {
                    AppResult.Success(insertedId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SQLiteConstraintException) {
                AppResult.Failure(AppError.Domain.DuplicateCategory)
            } catch (e: Exception) {
                AppResult.Failure(
                    AppError.Domain.StorageError(errorType = e.javaClass.simpleName),
                )
            }
        }
    }

    override suspend fun renameCategory(categoryId: Long, rawName: String): AppResult<Unit> {
        val (trimmed, validationError) = TextValidators.validateCategoryName(rawName)
        if (validationError != null || trimmed == null) {
            return AppResult.Failure(validationError ?: AppError.Validation.BlankCategoryName)
        }
        return mutex.withLock {
            try {
                when (categoryDao.renameCategoryIfUnique(id = categoryId, newName = trimmed)) {
                    CategoryRenameResult.SUCCESS -> AppResult.Success(Unit)
                    CategoryRenameResult.DUPLICATE -> AppResult.Failure(AppError.Domain.DuplicateCategory)
                    CategoryRenameResult.NOT_FOUND -> AppResult.Failure(AppError.Domain.CategoryNotFound)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SQLiteConstraintException) {
                AppResult.Failure(AppError.Domain.DuplicateCategory)
            } catch (e: Exception) {
                AppResult.Failure(
                    AppError.Domain.StorageError(errorType = e.javaClass.simpleName),
                )
            }
        }
    }

    override suspend fun deleteCategory(categoryId: Long): AppResult<Boolean> = mutex.withLock {
        try {
            val rowsDeleted = categoryDao.deleteCategoryById(categoryId)
            AppResult.Success(rowsDeleted > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Failure(
                AppError.Domain.StorageError(errorType = e.javaClass.simpleName),
            )
        }
    }
}

private fun CategoryWithCountRow.toDomain(): CategoryWithCount = CategoryWithCount(
    id = id,
    name = name,
    createdAt = createdAt,
    noteCount = noteCount,
)
