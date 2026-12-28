package com.bhnotes.app.data.util

/**
 * Injectable time source (UTC epoch milliseconds) for deterministic testing.
 */
interface Clock {
    fun nowMillis(): Long
}

/**
 * Production clock backed by system UTC epoch time.
 */
class SystemClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
