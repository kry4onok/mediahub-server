package io.github.kry4onok.mediahub.runtime

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.TimeSource

class GrpcReadPolicy(
    private val budgetMillis: Long = 2_000,
    private val attempts: Int = 3,
    private val initialBackoffMillis: Long = 100,
) {
    init {
        require(budgetMillis > 0 && attempts > 0 && initialBackoffMillis >= 0)
    }

    suspend fun <T> execute(block: suspend (remainingMillis: Long) -> T): T {
        val started = TimeSource.Monotonic.markNow()
        val result =
            withTimeoutOrNull(budgetMillis) {
                var attempt = 0
                while (true) {
                    attempt++
                    try {
                        val remaining = (budgetMillis - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(1)
                        return@withTimeoutOrNull Value(block(remaining))
                    } catch (cause: Exception) {
                        val status =
                            when (cause) {
                                is StatusException -> cause.status.code
                                is StatusRuntimeException -> cause.status.code
                                else -> throw cause
                            }
                        if (status != Status.Code.UNAVAILABLE || attempt >= attempts) throw cause
                        val backoff = initialBackoffMillis * (1L shl (attempt - 1).coerceAtMost(10))
                        delay(backoff + Random.nextLong(0, backoff / 4 + 1))
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("Unreachable")
            } ?: throw Status.DEADLINE_EXCEEDED.withDescription("Dependency deadline exceeded").asException()
        return result.value
    }

    private class Value<T>(
        val value: T,
    )
}
