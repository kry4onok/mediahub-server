package io.github.kry4onok.mediahub.runtime

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.header
import io.ktor.server.response.respond
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.sql.SQLException
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

class RequestIdContext(
    val id: String,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RequestIdContext>
}

@Serializable
data class ErrorBody(
    val code: String,
    val message: String,
)

class ApiError(
    val status: HttpStatusCode,
    val code: String,
    val message: String,
)

fun Application.configureApi(
    config: RuntimeConfig,
    classify: (Throwable) -> ApiError? = { null },
) {
    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }
    intercept(ApplicationCallPipeline.Setup) {
        val supplied = call.request.headers["X-Request-ID"]
        val id = supplied?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,100}")) } ?: UUID.randomUUID().toString()
        call.response.header("X-Request-ID", id)
        withContext(RequestIdContext(id)) { proceed() }
    }
    install(CallLogging) { mdc("requestId") { it.response.headers["X-Request-ID"] } }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            val error =
                classify(cause) ?: when {
                    cause is ContentTransformationException || cause is BadRequestException ->
                        ApiError(HttpStatusCode.BadRequest, "invalid_request", "Request is missing or malformed")
                    generateSequence(cause) { it.cause }.filterIsInstance<SQLException>().any {
                        it.sqlState?.take(2) in setOf("08", "53", "57") || it.sqlState == "57014"
                    } -> ApiError(HttpStatusCode.ServiceUnavailable, "database_unavailable", "Database temporarily unavailable")
                    else -> {
                        call.application.log.error("Unhandled server error, request {}", call.response.headers["X-Request-ID"], cause)
                        ApiError(HttpStatusCode.InternalServerError, "internal_server_error", "Internal server error")
                    }
                }
            call.respond(error.status, ErrorBody(error.code, error.message))
        }
        status(HttpStatusCode.NotFound) { call, _ ->
            call.respond(HttpStatusCode.NotFound, ErrorBody("route_not_found", "Route not found"))
        }
    }
    install(Authentication) {
        jwt("auth-jwt") {
            realm = "MediaHub"
            verifier(
                JWT
                    .require(Algorithm.HMAC256(config.jwtSecret))
                    .withIssuer(config.jwtIssuer)
                    .withAudience(config.jwtAudience)
                    .build(),
            )
            validate { credentials ->
                credentials.payload.subject?.let { subject ->
                    runCatching { UUID.fromString(subject) }.getOrNull()?.let { JWTPrincipal(credentials.payload) }
                }
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorBody("unauthorized", "Access token is missing, invalid, or expired"))
            }
        }
    }
}
