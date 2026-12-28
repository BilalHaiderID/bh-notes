package com.bhnotes.app.ui.util

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Locale-aware timestamp formatting for UTC epoch millisecond note dates.
 */
object DateFormatters {

    fun formatCardDate(epochMillis: Long): String = formatDateTime(epochMillis)

    fun formatEditorTimestamp(epochMillis: Long): String = formatDateTime(epochMillis)

    private fun formatDateTime(epochMillis: Long): String =
        DateFormat.getDateTimeInstance(
            DateFormat.MEDIUM,
            DateFormat.SHORT,
            Locale.getDefault(),
        ).format(Date(epochMillis))
}
