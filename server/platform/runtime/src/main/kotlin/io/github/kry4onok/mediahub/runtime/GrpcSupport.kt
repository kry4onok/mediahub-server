package io.github.kry4onok.mediahub.runtime

import io.grpc.ClientInterceptor
import io.grpc.Metadata
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import io.grpc.stub.MetadataUtils
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import java.sql.SQLException
import java.util.UUID

private val tokenKey = Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER)
private val requestIdKey = Metadata.Key.of("x-request-id", Metadata.ASCII_STRING_MARSHALLER)

class GrpcServiceAuth(
    private val expected: String,
) : ServerInterceptor {
    override fun <ReqT : Any, RespT : Any> interceptCall(
        call: ServerCall<ReqT, RespT>,
        headers: Metadata,
        next: ServerCallHandler<ReqT, RespT>,
    ): ServerCall.Listener<ReqT> {
        val supplied = headers.get(tokenKey).orEmpty()
        if (!MessageDigest.isEqual(expected.toByteArray(), supplied.toByteArray())) {
            call.close(Status.UNAUTHENTICATED.withDescription("Invalid service credentials"), Metadata())
            return object : ServerCall.Listener<ReqT>() {}
        }
        val id = headers.get(requestIdKey)?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,100}")) } ?: UUID.randomUUID().toString()
        LoggerFactory.getLogger(GrpcServiceAuth::class.java).info("RPC {} requestId={}", call.methodDescriptor.fullMethodName, id)
        return next.startCall(call, headers)
    }
}

fun serviceHeaders(
    token: String,
    requestId: String?,
): ClientInterceptor {
    val headers = Metadata()
    headers.put(tokenKey, token)
    requestId?.let { headers.put(requestIdKey, it) }
    return MetadataUtils.newAttachHeadersInterceptor(headers)
}

fun rpcUuid(value: String): UUID =
    try {
        UUID.fromString(value).also { require(it.toString().equals(value, ignoreCase = true)) }
    } catch (_: IllegalArgumentException) {
        throw Status.INVALID_ARGUMENT.withDescription("id must be a UUID").asException()
    }

suspend fun <T> grpcBoundary(block: suspend () -> T): T =
    try {
        block()
    } catch (cause: CancellationException) {
        throw cause
    } catch (cause: StatusException) {
        throw cause
    } catch (cause: StatusRuntimeException) {
        throw cause
    } catch (cause: Exception) {
        LoggerFactory.getLogger("GrpcBoundary").error("RPC failed", cause)
        val databaseUnavailable =
            generateSequence(cause as Throwable) { it.cause }.filterIsInstance<SQLException>().any {
                it.sqlState?.take(2) in setOf("08", "53", "57")
            }
        throw (if (databaseUnavailable) Status.UNAVAILABLE else Status.INTERNAL)
            .withDescription("Service could not complete the request")
            .asException()
    }
