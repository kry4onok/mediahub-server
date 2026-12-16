package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.EmailAlreadyExistsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidDisplayNameException
import io.github.kry4onok.mediahub.identity.application.error.InvalidEmailException
import io.github.kry4onok.mediahub.identity.application.error.InvalidPasswordException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.PasswordHasher
import io.github.kry4onok.mediahub.identity.port.UserEmailConflictException
import io.github.kry4onok.mediahub.identity.port.UserRepository
import org.apache.commons.validator.routines.EmailValidator
import java.time.Clock
import java.util.UUID

class RegisterUser(
    private val userRepository: UserRepository,
    private val passwordHasher: PasswordHasher,
    private val clock: Clock = Clock.systemUTC(),
    private val generateId: () -> UUID = UUID::randomUUID,
) {
    private val emailValidator = EmailValidator.getInstance()

    suspend fun register(
        email: String,
        password: String,
        displayName: String,
    ): User {
        val normalizedEmail = email.trim().lowercase()
        val normalizedDisplayName = displayName.trim()

        if (!emailValidator.isValid(normalizedEmail)) {
            throw InvalidEmailException()
        }

        if (password.length < 8) {
            throw InvalidPasswordException(
                "Password must be at least 8 characters long",
            )
        }

        if (password.toByteArray(Charsets.UTF_8).size > MAX_PASSWORD_BYTES) {
            throw InvalidPasswordException(
                "Password must not exceed $MAX_PASSWORD_BYTES UTF-8 bytes",
            )
        }

        if (normalizedDisplayName.codePointCount(0, normalizedDisplayName.length) !in 2..50) {
            throw InvalidDisplayNameException(
                "Display name must be between 2 and 50 characters long",
            )
        }

        if (userRepository.findByEmail(normalizedEmail) != null) {
            throw EmailAlreadyExistsException(normalizedEmail)
        }

        val passwordHash = passwordHasher.hash(password)
        val user =
            User(
                id = generateId(),
                email = normalizedEmail,
                displayName = normalizedDisplayName,
                passwordHash = passwordHash,
                createdAt = clock.instant(),
            )

        return try {
            userRepository.create(user)
        } catch (_: UserEmailConflictException) {
            throw EmailAlreadyExistsException(normalizedEmail)
        }
    }

    private companion object {
        const val MAX_PASSWORD_BYTES = 72
    }
}
