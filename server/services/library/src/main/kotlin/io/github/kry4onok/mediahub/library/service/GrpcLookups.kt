package io.github.kry4onok.mediahub.library.service

import io.github.kry4onok.mediahub.contracts.v1.CatalogServiceGrpcKt
import io.github.kry4onok.mediahub.contracts.v1.GetMediaRequest
import io.github.kry4onok.mediahub.contracts.v1.GetUserRequest
import io.github.kry4onok.mediahub.contracts.v1.IdentityServiceGrpcKt
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyTimeoutException
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyUnavailableException
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.github.kry4onok.mediahub.library.port.UserLookup
import io.github.kry4onok.mediahub.runtime.GrpcReadPolicy
import io.github.kry4onok.mediahub.runtime.RequestIdContext
import io.github.kry4onok.mediahub.runtime.RuntimeConfig
import io.github.kry4onok.mediahub.runtime.serviceHeaders
import io.grpc.Channel
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.currentCoroutineContext
import java.util.UUID
import java.util.concurrent.TimeUnit

class GrpcMediaLookup(
    channel: Channel,
    private val config: RuntimeConfig,
) : MediaLookup {
    private val stub = CatalogServiceGrpcKt.CatalogServiceCoroutineStub(channel)

    override suspend fun findById(mediaId: UUID): MediaDetails? {
        val headers = serviceHeaders(config.serviceToken, currentCoroutineContext()[RequestIdContext]?.id)
        val media =
            dependencyRead("catalog", config) { remaining ->
                stub
                    .withInterceptors(headers)
                    .withDeadlineAfter(remaining, TimeUnit.MILLISECONDS)
                    .getMedia(GetMediaRequest.newBuilder().setId(mediaId.toString()).build())
            } ?: return null
        if (media.id != mediaId.toString() || media.totalUnits < 1) {
            throw LibraryDependencyUnavailableException("catalog", Status.DATA_LOSS.asException())
        }
        return MediaDetails(mediaId, media.totalUnits)
    }
}

class GrpcUserLookup(
    channel: Channel,
    private val config: RuntimeConfig,
) : UserLookup {
    private val stub = IdentityServiceGrpcKt.IdentityServiceCoroutineStub(channel)

    override suspend fun exists(userId: UUID): Boolean {
        val headers = serviceHeaders(config.serviceToken, currentCoroutineContext()[RequestIdContext]?.id)
        val user =
            dependencyRead("identity", config) { remaining ->
                stub
                    .withInterceptors(headers)
                    .withDeadlineAfter(remaining, TimeUnit.MILLISECONDS)
                    .getUser(GetUserRequest.newBuilder().setId(userId.toString()).build())
            } ?: return false
        if (user.id != userId.toString()) throw LibraryDependencyUnavailableException("identity", Status.DATA_LOSS.asException())
        return true
    }
}

private suspend fun <T> dependencyRead(
    name: String,
    config: RuntimeConfig,
    block: suspend (Long) -> T,
): T? =
    try {
        GrpcReadPolicy(config.rpcDeadlineMillis, config.rpcMaxAttempts).execute(block)
    } catch (cause: StatusException) {
        mapDependencyFailure(name, cause, cause.status.code)
    } catch (cause: StatusRuntimeException) {
        mapDependencyFailure(name, cause, cause.status.code)
    }

private fun mapDependencyFailure(
    name: String,
    cause: Throwable,
    status: Status.Code,
): Nothing? =
    when (status) {
        Status.Code.NOT_FOUND -> null
        Status.Code.DEADLINE_EXCEEDED -> throw LibraryDependencyTimeoutException(name, cause)
        else -> throw LibraryDependencyUnavailableException(name, cause)
    }
