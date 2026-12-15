package com.bitdesal.tabala.auth

import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

private const val MAX_TRACKED_KEYS = 10_000

sealed interface RateLimitDecision {
    data object Allowed : RateLimitDecision
    data class Blocked(val retryAfterSeconds: Long) : RateLimitDecision
}

class SlidingWindowRateLimiter(
    private val maxRequests: Int,
    private val windowSeconds: Long,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val buckets = ConcurrentHashMap<String, ArrayDeque<Instant>>()

    fun check(key: String): RateLimitDecision {
        val now = clock.instant()
        val windowStart = now.minusSeconds(windowSeconds)

        if (buckets.size >= MAX_TRACKED_KEYS) {
            pruneExpiredBuckets(windowStart)
        }

        val queue = buckets.computeIfAbsent(key) { ArrayDeque() }
        synchronized(queue) {
            while (queue.isNotEmpty() && !queue.first().isAfter(windowStart)) {
                queue.removeFirst()
            }
            if (queue.size >= maxRequests) {
                val oldest = queue.first()
                val unlockAt = oldest.plusSeconds(windowSeconds)
                val retryAfter = (unlockAt.epochSecond - now.epochSecond).coerceAtLeast(1L)
                return RateLimitDecision.Blocked(retryAfter)
            }
            queue.addLast(now)
            return RateLimitDecision.Allowed
        }
    }

    private fun pruneExpiredBuckets(windowStart: Instant) {
        for ((key, queue) in buckets) {
            val empty = synchronized(queue) {
                while (queue.isNotEmpty() && !queue.first().isAfter(windowStart)) {
                    queue.removeFirst()
                }
                queue.isEmpty()
            }
            if (empty) {
                buckets.remove(key, queue)
            }
        }
    }
}

class AuthRateLimiters(
    clock: Clock = Clock.systemUTC(),
) {
    val googleLogin = SlidingWindowRateLimiter(
        maxRequests = 20,
        windowSeconds = 15L * 60L,
        clock = clock,
    )
    val refresh = SlidingWindowRateLimiter(
        maxRequests = 60,
        windowSeconds = 60L,
        clock = clock,
    )
}
