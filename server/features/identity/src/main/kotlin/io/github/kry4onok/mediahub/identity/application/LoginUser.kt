package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.InvalidCredentialsException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.AccessTokenIssuer
import io.github.kry4onok.mediahub.identity.port.IssuedAccessToken
import io.github.kry4onok.mediahub.identity.port.PasswordHasher
import io.github.kry4onok.mediahub.identity.port.UserRepository

class LoginUser(
    private val userRepository: UserRepository,
    private val passwordHasher: PasswordHasher,
    private val accessTokenIssuer: AccessTokenIssuer,
) {
    suspend fun login(
        email: String,
        password: String,
    ): LoginResult {
        val normalizedEmail = email.trim().lowercase()
        val user =
            userRepository.findByEmail(normalizedEmail)
                ?: throw InvalidCredentialsException()

        if (!passwordHasher.matches(password, user.passwordHash)) {
            throw InvalidCredentialsException()
        }

        return LoginResult(
            user = user,
            accessToken = accessTokenIssuer.issue(user.id),
        )
    }
}

data class LoginResult(
    val user: User,
    val accessToken: IssuedAccessToken,
)
