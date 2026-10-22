package io.github.kry4onok.mediahub

import com.zaxxer.hikari.HikariDataSource
import io.github.kry4onok.mediahub.catalog.application.CreateMediaItem
import io.github.kry4onok.mediahub.catalog.application.GetMediaItem
import io.github.kry4onok.mediahub.catalog.application.SearchMediaItems
import io.github.kry4onok.mediahub.catalog.infrastructure.persistence.JpaMediaRepository
import io.github.kry4onok.mediahub.identity.application.GetUserProfile
import io.github.kry4onok.mediahub.identity.application.LoginUser
import io.github.kry4onok.mediahub.identity.application.RegisterUser
import io.github.kry4onok.mediahub.identity.application.UpdateUserProfile
import io.github.kry4onok.mediahub.identity.infrastructure.persistence.JpaUserRepository
import io.github.kry4onok.mediahub.identity.infrastructure.security.BCryptPasswordHasher
import io.github.kry4onok.mediahub.identity.infrastructure.security.JwtAccessTokenService
import io.github.kry4onok.mediahub.infrastructure.database.DatabaseFactory
import io.github.kry4onok.mediahub.infrastructure.database.JpaFactory
import io.github.kry4onok.mediahub.library.application.AddLibraryEntry
import io.github.kry4onok.mediahub.library.application.DeleteLibraryEntry
import io.github.kry4onok.mediahub.library.application.GetLibraryEntries
import io.github.kry4onok.mediahub.library.application.UpdateLibraryEntry
import io.github.kry4onok.mediahub.library.infrastructure.persistence.JpaLibraryRepository
import io.github.kry4onok.mediahub.library.port.MediaDetails
import io.github.kry4onok.mediahub.library.port.MediaLookup
import io.ktor.server.config.ApplicationConfig
import jakarta.persistence.EntityManagerFactory
import java.time.Duration

internal class ApplicationDependencies private constructor(
    private val dataSource: HikariDataSource,
    private val entityManagerFactory: EntityManagerFactory,
    val jwtAccessTokenService: JwtAccessTokenService,
    val jwtRealm: String,
    val registerUser: RegisterUser,
    val loginUser: LoginUser,
    val getUserProfile: GetUserProfile,
    val updateUserProfile: UpdateUserProfile,
    val createMediaItem: CreateMediaItem,
    val getMediaItem: GetMediaItem,
    val searchMediaItems: SearchMediaItems,
    val addLibraryEntry: AddLibraryEntry,
    val getLibraryEntries: GetLibraryEntries,
    val updateLibraryEntry: UpdateLibraryEntry,
    val deleteLibraryEntry: DeleteLibraryEntry,
) : AutoCloseable {

    override fun close() {
        try {
            entityManagerFactory.close()
        } finally {
            dataSource.close()
        }
    }

    companion object {
        fun create(config: ApplicationConfig): ApplicationDependencies {
            val dataSource = DatabaseFactory.create(config)
            var entityManagerFactory: EntityManagerFactory? = null

            return try {
                entityManagerFactory = JpaFactory.create(dataSource)

                val jwtConfig = config.config("jwt")
                val jwtAccessTokenService = JwtAccessTokenService(
                    secret = jwtConfig.property("secret").getString(),
                    issuer = jwtConfig.property("issuer").getString(),
                    audience = jwtConfig.property("audience").getString(),
                    ttl = Duration.ofSeconds(
                        jwtConfig.property("accessTokenTtlSeconds").getString().toLong(),
                    ),
                )

                val userRepository = JpaUserRepository(entityManagerFactory)
                val mediaRepository = JpaMediaRepository(entityManagerFactory)
                val libraryRepository = JpaLibraryRepository(entityManagerFactory)
                val passwordHasher = BCryptPasswordHasher()
                val mediaLookup = MediaLookup { mediaId ->
                    mediaRepository.findById(mediaId)?.let { media ->
                        MediaDetails(media.id, media.totalUnits)
                    }
                }

                ApplicationDependencies(
                    dataSource = dataSource,
                    entityManagerFactory = entityManagerFactory,
                    jwtAccessTokenService = jwtAccessTokenService,
                    jwtRealm = jwtConfig.property("realm").getString(),
                    registerUser = RegisterUser(userRepository, passwordHasher),
                    loginUser = LoginUser(userRepository, passwordHasher, jwtAccessTokenService),
                    getUserProfile = GetUserProfile(userRepository),
                    updateUserProfile = UpdateUserProfile(userRepository),
                    createMediaItem = CreateMediaItem(mediaRepository),
                    getMediaItem = GetMediaItem(mediaRepository),
                    searchMediaItems = SearchMediaItems(mediaRepository),
                    addLibraryEntry = AddLibraryEntry(libraryRepository, mediaLookup),
                    getLibraryEntries = GetLibraryEntries(libraryRepository),
                    updateLibraryEntry = UpdateLibraryEntry(libraryRepository, mediaLookup),
                    deleteLibraryEntry = DeleteLibraryEntry(libraryRepository),
                )
            } catch (cause: Throwable) {
                try {
                    entityManagerFactory?.close()
                } finally {
                    dataSource.close()
                }
                throw cause
            }
        }
    }
}
