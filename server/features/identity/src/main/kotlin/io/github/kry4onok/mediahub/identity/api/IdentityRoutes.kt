package io.github.kry4onok.mediahub.identity.api

import io.github.kry4onok.mediahub.identity.application.GetUserProfile
import io.github.kry4onok.mediahub.identity.application.LoginUser
import io.github.kry4onok.mediahub.identity.application.RegisterUser
import io.github.kry4onok.mediahub.identity.application.UpdateUserProfile
import io.github.kry4onok.mediahub.identity.domain.User
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.util.UUID

fun Route.identityRoutes(
    registerUser: RegisterUser,
    loginUser: LoginUser,
    getUserProfile: GetUserProfile,
    updateUserProfile: UpdateUserProfile,
) {
    route("/api/v1/identity") {
        get("/health") {
            call.respondText("identity: ok")
        }

        post("/register") {
            val request = call.receive<RegisterUserRequest>()
            val user =
                registerUser.register(
                    email = request.email,
                    password = request.password,
                    displayName = request.displayName,
                )
            call.respond(HttpStatusCode.Created, user.toResponse())
        }

        post("/login") {
            val request = call.receive<LoginRequest>()
            val result = loginUser.login(request.email, request.password)
            call.respond(
                AuthResponse(
                    accessToken = result.accessToken.value,
                    expiresAt = result.accessToken.expiresAt.toString(),
                    user = result.user.toResponse(),
                ),
            )
        }

        authenticate("auth-jwt") {
            get("/me") {
                val user = getUserProfile.get(call.authenticatedUserId())
                call.respond(user.toResponse())
            }

            patch("/me") {
                val request = call.receive<UpdateProfileRequest>()
                val user =
                    updateUserProfile.updateDisplayName(
                        userId = call.authenticatedUserId(),
                        displayName = request.displayName,
                    )
                call.respond(user.toResponse())
            }
        }
    }
}

private fun ApplicationCall.authenticatedUserId(): UUID {
    val subject =
        principal<JWTPrincipal>()?.payload?.subject
            ?: error("JWT principal has no subject")
    return UUID.fromString(subject)
}

private fun User.toResponse(): UserResponse =
    UserResponse(
        id = id.toString(),
        email = email,
        displayName = displayName,
        createdAt = createdAt.toString(),
    )

@Serializable
private data class RegisterUserRequest(
    val email: String,
    val password: String,
    val displayName: String,
)

@Serializable
private data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
private data class UpdateProfileRequest(
    val displayName: String,
)

@Serializable
private data class AuthResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresAt: String,
    val user: UserResponse,
)

@Serializable
private data class UserResponse(
    val id: String,
    val email: String,
    val displayName: String,
    val createdAt: String,
)
