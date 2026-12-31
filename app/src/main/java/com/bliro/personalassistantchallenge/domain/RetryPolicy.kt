package com.bliro.personalassistantchallenge.domain

import kotlin.random.Random

class RetryPolicy(
    private val baseDelayMillis: Long = 2_000,
    private val maxDelayMillis: Long = 30_000,
    /** Returns a value from 0.0 to 1.0. Injected so tests are predictable. */
    private val random: () -> Double = Random.Default::nextDouble,
) {
    // Stub for the red step.
    fun delayMillis(failedAttempts: Int): Long = 0
}
