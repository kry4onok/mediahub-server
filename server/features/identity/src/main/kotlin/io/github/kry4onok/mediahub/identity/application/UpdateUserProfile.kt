package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.InvalidDisplayNameException
import io.github.kry4onok.mediahub.identity.application.error.UserNotFoundException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.UserRepository
import java.util.UUID

class UpdateUserProfile(
    private val userRepository: UserRepository,
) {
    suspend fun updateDisplayName(
        userId: UUID,
        displayName: String,
    ): User {
        val normalizedDisplayName = displayName.trim()
        if (normalizedDisplayName.codePointCount(0, normalizedDisplayName.length) !in 2..50) {
            throw InvalidDisplayNameException(
                "Display name must be between 2 and 50 characters long",
            )
        }

        return userRepository.updateDisplayName(userId, normalizedDisplayName)
            ?: throw UserNotFoundException()
    }
}
