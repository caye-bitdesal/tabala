package com.bitdesal.tabala.http

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TokenBucketStoreTest {

    private class FakeClock(var current: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = current
        fun advanceSeconds(seconds: Long) {
            current = current.plusSeconds(seconds)
        }

        fun advanceMillis(millis: Long) {
            current = current.plusMillis(millis)
        }
    }

    @Test
    fun `all five rate limit scopes enforce exact thresholds, Retry-After, and window reset`() {
        val expectedSpecs = mapOf(
            RateLimitScope.PUBLIC to (120 to 60L),
            RateLimitScope.PRIVATE to (300 to 60L),
            RateLimitScope.AUTH_GOOGLE to (20 to 900L),
            RateLimitScope.AUTH_REFRESH to (60 to 60L),
            RateLimitScope.UPLOAD to (30 to 60L),
        )
        assertEquals(RateLimitScope.entries.toSet(), expectedSpecs.keys)

        for ((scope, expected) in expectedSpecs) {
            val (maxRequests, windowSeconds) = expected
            assertEquals(maxRequests, scope.maxRequests, "Unexpected maxRequests for $scope")
            assertEquals(windowSeconds, scope.windowSeconds, "Unexpected windowSeconds for $scope")

            val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
            val store = TokenBucketStore(clock = clock)
            val key = "key-$scope"

            repeat(maxRequests) { index ->
                val result = store.tryConsume(scope, key)
                assertEquals(
                    RateLimitResult.Allowed,
                    result,
                    "Expected request ${index + 1}/$maxRequests for $scope to be allowed",
                )
            }

            val rejectedAtStart = assertIs<RateLimitResult.Rejected>(
                store.tryConsume(scope, key),
                "Expected request ${maxRequests + 1} for $scope to be rejected",
            )
            assertEquals(windowSeconds, rejectedAtStart.retryAfterSeconds)

            // One second before window expiry -> still rejected with Retry-After = 1.
            clock.advanceSeconds(windowSeconds - 1L)
            val rejectedNearReset = assertIs<RateLimitResult.Rejected>(store.tryConsume(scope, key))
            assertEquals(1L, rejectedNearReset.retryAfterSeconds)

            // Advancing the final second resets the window.
            clock.advanceSeconds(1L)
            assertEquals(RateLimitResult.Allowed, store.tryConsume(scope, key))
        }
    }

    @Test
    fun `sliding window computes ceiling Retry-After for partial bursts and fractional milliseconds`() {
        val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
        val store = TokenBucketStore(clock = clock)
        val ip = "203.0.113.10"

        // 10 requests at t = 0.000s
        repeat(10) {
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.AUTH_GOOGLE, ip))
        }

        // 10 more requests at t = 30.250s
        clock.advanceMillis(30_250L)
        repeat(10) {
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.AUTH_GOOGLE, ip))
        }

        // 21st request at t = 30.250s: oldest expires at 900.000s -> remaining = 869.750s -> ceil = 870s.
        val rejected = assertIs<RateLimitResult.Rejected>(store.tryConsume(RateLimitScope.AUTH_GOOGLE, ip))
        assertEquals(870L, rejected.retryAfterSeconds)

        // Waiting retryAfterSeconds guarantees the first 10 slots have expired.
        clock.advanceSeconds(rejected.retryAfterSeconds)
        repeat(10) {
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.AUTH_GOOGLE, ip))
        }
        assertIs<RateLimitResult.Rejected>(store.tryConsume(RateLimitScope.AUTH_GOOGLE, ip))
    }

    @Test
    fun `scopes and keys are isolated from each other`() {
        val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
        val store = TokenBucketStore(clock = clock)

        repeat(RateLimitScope.UPLOAD.maxRequests) {
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.UPLOAD, "user-1"))
        }
        assertIs<RateLimitResult.Rejected>(store.tryConsume(RateLimitScope.UPLOAD, "user-1"))

        // Same user in PRIVATE scope and different user in UPLOAD scope are unaffected.
        assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.PRIVATE, "user-1"))
        assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.UPLOAD, "user-2"))

        // Exhausting PUBLIC for one IP does not affect AUTH_GOOGLE or another IP.
        repeat(RateLimitScope.PUBLIC.maxRequests) {
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.PUBLIC, "198.51.100.1"))
        }
        assertIs<RateLimitResult.Rejected>(store.tryConsume(RateLimitScope.PUBLIC, "198.51.100.1"))
        assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.PUBLIC, "198.51.100.2"))
        assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.AUTH_GOOGLE, "198.51.100.1"))
    }

    @Test
    fun `eviction keeps map size strictly bounded under synthetic unique-IP flood`() {
        val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
        val store = TokenBucketStore(clock = clock, maxKeysPerScope = DEFAULT_MAX_KEYS_PER_SCOPE)

        val floodSize = 25_000
        for (i in 1..floodSize) {
            val syntheticIp = "10.0.${(i ushr 8) and 0xFF}.${i and 0xFF}"
            assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.PUBLIC, syntheticIp))
            if (i % 500 == 0) {
                assertTrue(
                    store.trackedKeyCount(RateLimitScope.PUBLIC) <= DEFAULT_MAX_KEYS_PER_SCOPE,
                    "Tracked key count exceeded cap at iteration $i: ${store.trackedKeyCount(RateLimitScope.PUBLIC)}",
                )
            }
        }
        assertTrue(store.trackedKeyCount(RateLimitScope.PUBLIC) <= DEFAULT_MAX_KEYS_PER_SCOPE)
        assertTrue(store.trackedKeyCount(RateLimitScope.PUBLIC) > 0)

        // Add one fresher key right before advancing past the first wave's window.
        clock.advanceSeconds(30L)
        assertEquals(RateLimitResult.Allowed, store.tryConsume(RateLimitScope.PUBLIC, "203.0.113.250"))

        // Advance so the initial flood is expired (>60s old) while the fresh key is still inside its window (31s old).
        clock.advanceSeconds(31L)
        val firstEvicted = store.evictStaleEntries()
        assertTrue(firstEvicted > 0)
        assertEquals(1, store.trackedKeyCount(RateLimitScope.PUBLIC))

        // Advance past the remaining key's window and evict everything.
        clock.advanceSeconds(30L)
        assertEquals(1, store.evictStaleEntries())
        assertEquals(0, store.trackedKeyCount(RateLimitScope.PUBLIC))
        assertEquals(0, store.totalTrackedKeyCount())
    }

    @Test
    fun `concurrent requests on the same key respect exact limit`() {
        val clock = FakeClock(Instant.parse("2026-08-15T18:00:00Z"))
        val store = TokenBucketStore(clock = clock)
        val allowedCount = AtomicInteger(0)
        val rejectedCount = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(8)

        try {
            val tasks = (1..80).map {
                Callable {
                    when (store.tryConsume(RateLimitScope.AUTH_GOOGLE, "198.51.100.55")) {
                        RateLimitResult.Allowed -> allowedCount.incrementAndGet()
                        is RateLimitResult.Rejected -> rejectedCount.incrementAndGet()
                    }
                }
            }
            executor.invokeAll(tasks).forEach { it.get() }
        } finally {
            executor.shutdownNow()
        }

        assertEquals(RateLimitScope.AUTH_GOOGLE.maxRequests, allowedCount.get())
        assertEquals(80 - RateLimitScope.AUTH_GOOGLE.maxRequests, rejectedCount.get())
    }
}
