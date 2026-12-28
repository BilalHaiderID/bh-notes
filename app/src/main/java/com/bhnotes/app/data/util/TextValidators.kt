package com.bhnotes.app.data.util

import com.bhnotes.app.model.AppError

/**
 * UTF-8 byte-size validation enforced before database writes (ADR-009).
 *
 * Measuring UTF-8 bytes rather than `String.length` reliably prevents
 * SQLite `CursorWindow` (~2 MB) exceptions when notes contain multi-byte
 * characters such as emoji or non-Latin scripts.
 */
object TextValidators {

    const val TITLE_MAX_BYTES = 1_024
    const val BODY_MAX_BYTES = 524_288
    const val CATEGORY_NAME_MAX_CHARS = 50
    const val CATEGORY_NAME_MAX_BYTES = 200

    fun utf8ByteSize(text: String): Int = text.toByteArray(Charsets.UTF_8).size

    fun isBlankNote(title: String, body: String): Boolean =
        title.trim().isEmpty() && body.trim().isEmpty()

    fun validateTitle(title: String): AppError.Validation? =
        if (utf8ByteSize(title) > TITLE_MAX_BYTES) {
            AppError.Validation.TitleTooLarge(TITLE_MAX_BYTES)
        } else {
            null
        }

    fun validateBody(body: String): AppError.Validation? =
        if (utf8ByteSize(body) > BODY_MAX_BYTES) {
            AppError.Validation.BodyTooLarge(BODY_MAX_BYTES)
        } else {
            null
        }

    fun validateNoteContent(title: String, body: String): AppError.Validation? =
        validateTitle(title) ?: validateBody(body)

    fun validateCategoryName(rawName: String): Pair<String?, AppError.Validation?> {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return null to AppError.Validation.BlankCategoryName
        }
        if (trimmed.length > CATEGORY_NAME_MAX_CHARS ||
            utf8ByteSize(trimmed) > CATEGORY_NAME_MAX_BYTES
        ) {
            return null to AppError.Validation.CategoryNameTooLong(
                maxChars = CATEGORY_NAME_MAX_CHARS,
                maxBytes = CATEGORY_NAME_MAX_BYTES,
            )
        }
        return trimmed to null
    }
}
