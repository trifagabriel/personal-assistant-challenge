package com.bliro.personalassistantchallenge.domain

import kotlin.random.Random

/**
 * Exponential backoff with jitter: 2, 4, 8, 16 seconds and so on, up to the cap.
 * Jitter takes away up to half of the delay, so many clients do not all retry
 * at the same moment, but no client retries immediately either.
 */
class RetryPolicy(
    private val baseDelayMillis: Long = 2_000,
    private val maxDelayMillis: Long = 30_000,
    /** Returns a value from 0.0 to 1.0. Injected so tests are predictable. */
    private val random: () -> Double = Random.Default::nextDouble,
) {
    fun delayMillis(failedAttempts: Int): Long {
        require(failedAttempts > 0) { "Backoff only applies after a failure" }
        var delay = baseDelayMillis
        repeat(failedAttempts - 1) { delay = (delay * 2).coerceAtMost(maxDelayMillis) }
        val half = delay / 2
        return half + (half * random()).toLong()
    }
}
