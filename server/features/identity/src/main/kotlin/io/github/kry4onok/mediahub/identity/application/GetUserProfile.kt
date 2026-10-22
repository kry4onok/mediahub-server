package io.github.kry4onok.mediahub.identity.application

import io.github.kry4onok.mediahub.identity.application.error.UserNotFoundException
import io.github.kry4onok.mediahub.identity.domain.User
import io.github.kry4onok.mediahub.identity.port.UserRepository
import java.util.UUID

class GetUserProfile(
    private val userRepository: UserRepository,
) {
    suspend fun get(userId: UUID): User =
        userRepository.findById(userId) ?: throw UserNotFoundException()
}
