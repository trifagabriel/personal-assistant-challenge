package com.bliro.personalassistantchallenge.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RetryPolicyTest {

    @Test
    fun `delay doubles after each failure up to the cap`() {
        val policy = RetryPolicy(random = { 1.0 })
        assertEquals(
            listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L),
            (1..6).map(policy::delayMillis),
        )
    }

    @Test
    fun `jitter removes at most half of the delay`() {
        assertEquals(4_000L, RetryPolicy(random = { 0.0 }).delayMillis(3))
        assertEquals(6_000L, RetryPolicy(random = { 0.5 }).delayMillis(3))
    }
}
