package io.github.kry4onok.mediahub.identity.service

import io.github.kry4onok.mediahub.contracts.v1.GetUserRequest
import io.github.kry4onok.mediahub.contracts.v1.IdentityServiceGrpcKt
import io.github.kry4onok.mediahub.contracts.v1.UserSummary
import io.github.kry4onok.mediahub.identity.api.identityRoutes
import io.github.kry4onok.mediahub.identity.application.GetUserProfile
import io.github.kry4onok.mediahub.identity.application.LoginUser
import io.github.kry4onok.mediahub.identity.application.RegisterUser
import io.github.kry4onok.mediahub.identity.application.UpdateUserProfile
import io.github.kry4onok.mediahub.identity.application.error.UserNotFoundException
import io.github.kry4onok.mediahub.identity.infrastructure.persistence.JpaUserRepository
import io.github.kry4onok.mediahub.identity.infrastructure.security.BCryptPasswordHasher
import io.github.kry4onok.mediahub.identity.infrastructure.security.JwtAccessTokenService
import io.github.kry4onok.mediahub.runtime.grpcBoundary
import io.github.kry4onok.mediahub.runtime.rpcUuid
import io.github.kry4onok.mediahub.runtime.runService
import io.github.kry4onok.mediahub.runtime.startGrpc
import io.grpc.Status
import io.ktor.server.plugins.swagger.swaggerUI
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.time.Duration

fun main() =
    runService("identity", ::identityError) { context ->
        val config = context.config
        val repository = JpaUserRepository(context.database.entityManagerFactory, context.database.dispatcher)
        val hasher = BCryptPasswordHasher()
        val tokens = JwtAccessTokenService(config.jwtSecret, config.jwtIssuer, config.jwtAudience, Duration.ofSeconds(config.jwtTtlSeconds))
        val profile = GetUserProfile(repository)
        startGrpc(context, IdentityGrpcService(profile))
        routing {
            get("/") { call.respondRedirect("/swagger") }
            swaggerUI(path = "swagger", swaggerFile = "openapi/documentation.yaml")
            identityRoutes(RegisterUser(repository, hasher), LoginUser(repository, hasher, tokens), profile, UpdateUserProfile(repository))
        }
    }

class IdentityGrpcService(
    private val profile: GetUserProfile,
) : IdentityServiceGrpcKt.IdentityServiceCoroutineImplBase() {
    override suspend fun getUser(request: GetUserRequest): UserSummary =
        grpcBoundary {
            val user =
                try {
                    profile.get(rpcUuid(request.id))
                } catch (_: UserNotFoundException) {
                    throw Status.NOT_FOUND.withDescription("User not found").asException()
                }
            UserSummary.newBuilder().setId(user.id.toString()).build()
        }
}
