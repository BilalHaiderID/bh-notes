package com.bhnotes.app.data.util

/**
 * Escapes SQLite `LIKE` wildcard characters (`\`, `%`, `_`) so user search
 * queries match literal characters (ADR-007).
 *
 * Pair with `ESCAPE '\'` in Room `@Query` bindings.
 */
object SqlEscaper {

    fun escapeLike(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\', '%', '_' -> {
                    append('\\')
                    append(ch)
                }
                else -> append(ch)
            }
        }
    }

    /**
     * Trims [query] and wraps the escaped text in `%...%` for substring search.
     * Returns `null` when [query] is null or blank.
     */
    fun toLikePattern(query: String?): String? {
        val trimmed = query?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return "%${escapeLike(trimmed)}%"
    }
}
