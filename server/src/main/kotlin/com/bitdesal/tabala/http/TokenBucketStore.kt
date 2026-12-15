package com.bitdesal.tabala.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

const val DEFAULT_MAX_KEYS_PER_SCOPE = 10_000
val RATE_LIMIT_EVICTION_INTERVAL: Duration = 5.minutes

private const val MILLIS_PER_SECOND = 1_000L
private const val EVICTION_TARGET_PERCENT = 90

private val logger = LoggerFactory.getLogger("TokenBucketStore")

enum class RateLimitKeyType {
    CLIENT_IP,
    USER_ID,
}

enum class RateLimitScope(
    val maxRequests: Int,
    val windowSeconds: Long,
    val keyType: RateLimitKeyType,
) {
    PUBLIC(maxRequests = 120, windowSeconds = 60L, keyType = RateLimitKeyType.CLIENT_IP),
    PRIVATE(maxRequests = 300, windowSeconds = 60L, keyType = RateLimitKeyType.USER_ID),
    AUTH_GOOGLE(maxRequests = 20, windowSeconds = 15L * 60L, keyType = RateLimitKeyType.CLIENT_IP),
    AUTH_REFRESH(maxRequests = 60, windowSeconds = 60L, keyType = RateLimitKeyType.CLIENT_IP),
    UPLOAD(maxRequests = 30, windowSeconds = 60L, keyType = RateLimitKeyType.USER_ID),
}

sealed interface RateLimitResult {
    data object Allowed : RateLimitResult
    data class Rejected(val retryAfterSeconds: Long) : RateLimitResult
}

class TokenBucketStore(
    private val clock: Clock = Clock.systemUTC(),
    private val maxKeysPerScope: Int = DEFAULT_MAX_KEYS_PER_SCOPE,
) {
    init {
        require(maxKeysPerScope > 0) { "maxKeysPerScope must be greater than 0" }
    }

    private class Bucket(initialActivityMillis: Long) {
        val timestampsMillis: ArrayDeque<Long> = ArrayDeque()

        @Volatile
        var lastActivityMillis: Long = initialActivityMillis
        var evicted: Boolean = false
    }

    private class ScopeState(val scope: RateLimitScope) {
        val buckets = ConcurrentHashMap<String, Bucket>()
        val evictionLock = Any()
    }

    private val scopeStates: EnumMap<RateLimitScope, ScopeState> =
        EnumMap<RateLimitScope, ScopeState>(RateLimitScope::class.java).apply {
            for (scope in RateLimitScope.entries) {
                put(scope, ScopeState(scope))
            }
        }

    fun tryConsume(scope: RateLimitScope, key: String): RateLimitResult {
        val state = requireNotNull(scopeStates[scope]) { "Missing state for scope $scope" }
        val nowMillis = clock.millis()
        val windowMillis = scope.windowSeconds * MILLIS_PER_SECOND
        val windowStartMillis = nowMillis - windowMillis

        while (true) {
            val bucket = state.buckets[key] ?: obtainOrCreateBucket(state, key, nowMillis, windowStartMillis)
            val result = synchronized(bucket) {
                if (bucket.evicted) {
                    null
                } else {
                    pruneExpiredTimestamps(bucket, windowStartMillis)
                    if (bucket.timestampsMillis.size >= scope.maxRequests) {
                        val oldestMillis = bucket.timestampsMillis.first()
                        val remainingMillis = (oldestMillis + windowMillis) - nowMillis
                        val retryAfterSeconds = ((remainingMillis + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND)
                            .coerceAtLeast(1L)
                        RateLimitResult.Rejected(retryAfterSeconds)
                    } else {
                        bucket.timestampsMillis.addLast(nowMillis)
                        bucket.lastActivityMillis = nowMillis
                        RateLimitResult.Allowed
                    }
                }
            }
            if (result != null) {
                return result
            }
        }
    }

    fun evictStaleEntries(): Int {
        val nowMillis = clock.millis()
        var totalRemoved = 0
        for (state in scopeStates.values) {
            val windowStartMillis = nowMillis - (state.scope.windowSeconds * MILLIS_PER_SECOND)
            totalRemoved += evictExpiredForScope(state, windowStartMillis)
        }
        return totalRemoved
    }

    fun startEvictionJob(
        scope: CoroutineScope,
        interval: Duration = RATE_LIMIT_EVICTION_INTERVAL,
    ): Job = scope.launch {
        while (isActive) {
            delay(interval)
            try {
                val evicted = evictStaleEntries()
                if (evicted > 0) {
                    logger.debug("Evicted {} stale rate-limit buckets", evicted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Rate-limit bucket eviction failed: {}", e.message)
            }
        }
    }

    fun trackedKeyCount(scope: RateLimitScope): Int =
        requireNotNull(scopeStates[scope]) { "Missing state for scope $scope" }.buckets.size

    fun totalTrackedKeyCount(): Int = scopeStates.values.sumOf { it.buckets.size }

    private fun obtainOrCreateBucket(
        state: ScopeState,
        key: String,
        nowMillis: Long,
        windowStartMillis: Long,
    ): Bucket {
        if (state.buckets.size < maxKeysPerScope) {
            val candidate = state.buckets.computeIfAbsent(key) { Bucket(nowMillis) }
            if (state.buckets.size > maxKeysPerScope) {
                synchronized(state.evictionLock) {
                    if (state.buckets.size > maxKeysPerScope) {
                        evictForCapacity(state, windowStartMillis, protectedKey = key)
                    }
                }
            }
            return candidate
        }

        return synchronized(state.evictionLock) {
            val existing = state.buckets[key]
            if (existing != null) {
                existing
            } else {
                if (state.buckets.size >= maxKeysPerScope) {
                    evictForCapacity(state, windowStartMillis)
                }
                val created = Bucket(nowMillis)
                state.buckets.putIfAbsent(key, created) ?: created
            }
        }
    }

    private fun evictForCapacity(
        state: ScopeState,
        windowStartMillis: Long,
        protectedKey: String? = null,
    ) {
        evictExpiredForScope(state, windowStartMillis)
        if (state.buckets.size < maxKeysPerScope) {
            return
        }
        val targetSize = ((maxKeysPerScope * EVICTION_TARGET_PERCENT) / 100)
            .coerceAtMost(maxKeysPerScope - 1)
            .coerceAtLeast(0)
        val removeCount = state.buckets.size - targetSize
        if (removeCount <= 0) {
            return
        }
        val oldestKeys = state.buckets.entries
            .asSequence()
            .filter { it.key != protectedKey }
            .map { it.key to it.value.lastActivityMillis }
            .sortedBy { it.second }
            .take(removeCount)
            .toList()
        for ((staleKey, _) in oldestKeys) {
            val removedBucket = state.buckets.remove(staleKey)
            if (removedBucket != null) {
                synchronized(removedBucket) {
                    removedBucket.evicted = true
                }
            }
        }
    }

    private fun evictExpiredForScope(state: ScopeState, windowStartMillis: Long): Int {
        var removed = 0
        for ((key, bucket) in state.buckets) {
            var didRemove = false
            state.buckets.computeIfPresent(key) { _, existing ->
                if (existing !== bucket) {
                    existing
                } else {
                    synchronized(bucket) {
                        pruneExpiredTimestamps(bucket, windowStartMillis)
                        if (bucket.timestampsMillis.isEmpty() && bucket.lastActivityMillis <= windowStartMillis) {
                            bucket.evicted = true
                            didRemove = true
                            null
                        } else {
                            bucket
                        }
                    }
                }
            }
            if (didRemove) {
                removed++
            }
        }
        return removed
    }

    private fun pruneExpiredTimestamps(bucket: Bucket, windowStartMillis: Long) {
        while (bucket.timestampsMillis.isNotEmpty() && bucket.timestampsMillis.first() <= windowStartMillis) {
            bucket.timestampsMillis.removeFirst()
        }
    }
}
