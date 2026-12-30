package com.dot.gallery.cloud.tele2drive

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class Tele2DriveFloodWaitException(
    val seconds: Int,
    message: String
) : Exception(message)

/**
 * Shared Telegram FLOOD_WAIT coordinator mirrored on `Tele2Drive-main/src/flood-wait.js`.
 * Parses Telegram 429 / FLOOD_WAIT_X errors across TDLib calls, waits the requested delay
 * with cooperative coroutine cancellation, and retries cleanly without hammering Telegram.
 */
class Tele2DriveFloodWaitGate(
    private val maxAttempts: Int = 5,
    private val maxSingleWaitSec: Int = 600
) {
    private val mutex = Mutex()
    @Volatile
    private var blockedUntilMs: Long = 0L

    suspend fun <T> run(operation: String, block: suspend () -> T): T {
        var attempt = 0
        var totalWaitedMs = 0L
        while (true) {
            attempt++
            val waitNow = mutex.withLock {
                val now = System.currentTimeMillis()
                (blockedUntilMs - now).coerceAtLeast(0L)
            }
            if (waitNow > 0L) {
                delay(waitNow)
                totalWaitedMs += waitNow
            }
            try {
                return block()
            } catch (t: Throwable) {
                val floodSec = parseFloodWaitSeconds(t)
                if (floodSec <= 0 || attempt >= maxAttempts) {
                    throw t
                }
                if (floodSec > maxSingleWaitSec) {
                    throw Tele2DriveFloodWaitException(
                        floodSec,
                        "Telegram rate-limited $operation for ${floodSec}s. Please try again later."
                    )
                }
                val delayMs = (floodSec + 1L) * 1000L
                mutex.withLock {
                    val target = System.currentTimeMillis() + delayMs
                    if (target > blockedUntilMs) blockedUntilMs = target
                }
                delay(delayMs)
                totalWaitedMs += delayMs
            }
        }
    }

    companion object {
        private val regex1 = Regex("""FLOOD(?:_PREMIUM|_TEST_PHONE)?_WAIT_(\d+)""", RegexOption.IGNORE_CASE)
        private val regex2 = Regex("""retry\s+after\s+(\d+)""", RegexOption.IGNORE_CASE)
        private val regex3 = Regex("""wait\s+of\s+(\d+)\s+seconds?\s+is\s+required""", RegexOption.IGNORE_CASE)

        fun parseFloodWaitSeconds(t: Throwable): Int {
            if (t is Tele2DriveFloodWaitException) return t.seconds
            val msg = t.message.orEmpty()
            regex1.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            regex2.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            regex3.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            return 0
        }
    }
}
