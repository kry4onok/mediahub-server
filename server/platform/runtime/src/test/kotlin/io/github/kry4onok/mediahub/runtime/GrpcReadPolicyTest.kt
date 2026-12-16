package io.github.kry4onok.mediahub.runtime

import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GrpcReadPolicyTest {
    @Test
    fun `temporary outage retries but never exceeds attempt limit`() =
        runTest {
            var attempts = 0
            val result =
                GrpcReadPolicy(500, 3, 10).execute {
                    attempts++
                    if (attempts < 3) throw Status.UNAVAILABLE.asException()
                    "recovered"
                }
            assertEquals("recovered", result)
            assertEquals(3, attempts)
            attempts = 0
            assertFailsWith<StatusException> {
                GrpcReadPolicy(500, 3, 10).execute {
                    attempts++
                    throw Status.UNAVAILABLE.asException()
                }
            }
            assertEquals(3, attempts)
        }

    @Test
    fun `business failure is returned without retry`() =
        runTest {
            var attempts = 0
            val error =
                assertFailsWith<StatusException> {
                    GrpcReadPolicy(500, 3, 10).execute {
                        attempts++
                        throw Status.NOT_FOUND.asException()
                    }
                }
            assertEquals(Status.Code.NOT_FOUND, error.status.code)
            assertEquals(1, attempts)
        }

    @Test
    fun `deadline bounds complete operation including delays`() =
        runTest {
            val error =
                assertFailsWith<StatusException> {
                    GrpcReadPolicy(100, 3, 10).execute { delay(10_000) }
                }
            assertEquals(Status.Code.DEADLINE_EXCEEDED, error.status.code)
        }

    @Test
    fun `caller cancellation stops work without converting it into retry`() =
        runTest {
            val started = CompletableDeferred<Unit>()
            var attempts = 0
            var stopped = false
            val job =
                launch {
                    GrpcReadPolicy(10_000, 3, 10).execute {
                        attempts++
                        started.complete(Unit)
                        try {
                            delay(100_000)
                        } finally {
                            stopped = true
                        }
                    }
                }
            started.await()
            job.cancelAndJoin()
            assertTrue(stopped)
            assertEquals(1, attempts)
        }
}
