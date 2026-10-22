package io.github.kry4onok.mediahub.plugins

import io.github.kry4onok.mediahub.identity.infrastructure.security.JwtAccessTokenService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.response.respond
import java.util.UUID

fun Application.configureAuthentication(
    tokenService: JwtAccessTokenService,
    realmName: String,
) {
    install(Authentication) {
        jwt("auth-jwt") {
            realm = realmName
            verifier(tokenService.verifier())
            validate { credential ->
                val subject = credential.payload.subject
                val validUserId = subject?.let {
                    runCatching { UUID.fromString(it) }.getOrNull()
                }
                validUserId?.let { JWTPrincipal(credential.payload) }
            }
            challenge { _, _ ->
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiErrorResponse(
                        code = "unauthorized",
                        message = "Access token is missing, invalid, or expired",
                    ),
                )
            }
        }
    }
}
