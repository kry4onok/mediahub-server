package io.github.kry4onok.mediahub.client.core.network

import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    val id: String,
    val email: String,
    val displayName: String,
    val createdAt: String,
)

@Serializable
class AuthDto(
    val accessToken: String,
    val expiresAt: String,
    val user: UserDto,
    val tokenType: String = "Bearer",
) {
    override fun toString(): String = "AuthDto(user=${user.id}, token=<redacted>)"
}

@Serializable
data class MediaDto(
    val id: String,
    val provider: String,
    val externalId: String,
    val type: String,
    val title: String,
    val totalUnits: Int,
    val externalRating: Double? = null,
    val createdAt: String,
    val communityRating: Double? = null,
    val ratingsCount: Long = 0,
)

@Serializable
data class LibraryEntryDto(
    val id: String,
    val mediaId: String,
    val status: String,
    val progress: Int,
    val rating: Int? = null,
    val version: Long,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
)

@Serializable
class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class ProfileRequest(
    val displayName: String,
)

@Serializable
data class AddEntryRequest(
    val mediaId: String,
)

@Serializable
data class EntryUpdateRequest(
    val version: Long,
    val status: String? = null,
    val progress: Int? = null,
    val rating: Int? = null,
    val clearRating: Boolean = false,
)
