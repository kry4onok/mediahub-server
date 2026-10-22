package io.github.kry4onok.mediahub.plugins

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.application.error.MediaNotFoundException
import io.github.kry4onok.mediahub.identity.application.error.EmailAlreadyExistsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidCredentialsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidDisplayNameException
import io.github.kry4onok.mediahub.identity.application.error.InvalidEmailException
import io.github.kry4onok.mediahub.identity.application.error.InvalidPasswordException
import io.github.kry4onok.mediahub.identity.application.error.UserNotFoundException
import io.github.kry4onok.mediahub.library.application.error.ConcurrentLibraryUpdateException
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.application.error.MediaAlreadyInLibraryException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import kotlinx.serialization.Serializable

fun Application.configureStatusPages() {
    install(StatusPages) {
        exception<InvalidEmailException> { call, cause ->
            call.respondError(HttpStatusCode.BadRequest, "invalid_email", cause.message)
        }
        exception<InvalidPasswordException> { call, cause ->
            call.respondError(HttpStatusCode.BadRequest, "invalid_password", cause.message)
        }
        exception<InvalidDisplayNameException> { call, cause ->
            call.respondError(HttpStatusCode.BadRequest, "invalid_display_name", cause.message)
        }
        exception<EmailAlreadyExistsException> { call, cause ->
            call.respondError(HttpStatusCode.Conflict, "email_already_exists", cause.message)
        }
        exception<InvalidCredentialsException> { call, cause ->
            call.respondError(HttpStatusCode.Unauthorized, "invalid_credentials", cause.message)
        }
        exception<UserNotFoundException> { call, cause ->
            call.respondError(HttpStatusCode.NotFound, "user_not_found", cause.message)
        }

        exception<InvalidMediaItemException> { call, cause ->
            call.respondError(HttpStatusCode.BadRequest, "invalid_media_item", cause.message)
        }
        exception<MediaAlreadyExistsException> { call, cause ->
            call.respondError(HttpStatusCode.Conflict, "media_already_exists", cause.message)
        }
        exception<MediaNotFoundException> { call, cause ->
            call.respondError(HttpStatusCode.NotFound, "media_not_found", cause.message)
        }

        exception<InvalidLibraryEntryException> { call, cause ->
            call.respondError(HttpStatusCode.BadRequest, "invalid_library_entry", cause.message)
        }
        exception<LibraryEntryNotFoundException> { call, cause ->
            call.respondError(HttpStatusCode.NotFound, "library_entry_not_found", cause.message)
        }
        exception<LibraryMediaNotFoundException> { call, cause ->
            call.respondError(HttpStatusCode.NotFound, "media_not_found", cause.message)
        }
        exception<MediaAlreadyInLibraryException> { call, cause ->
            call.respondError(HttpStatusCode.Conflict, "media_already_in_library", cause.message)
        }
        exception<ConcurrentLibraryUpdateException> { call, cause ->
            call.respondError(HttpStatusCode.Conflict, "concurrent_library_update", cause.message)
        }

        exception<ContentTransformationException> { call, _ ->
            call.respondError(
                HttpStatusCode.BadRequest,
                "invalid_request_body",
                "Request body is missing or malformed",
            )
        }
        exception<BadRequestException> { call, cause ->
            call.respondError(
                HttpStatusCode.BadRequest,
                "bad_request",
                cause.message ?: "Bad request",
            )
        }

        status(HttpStatusCode.NotFound) { call, status ->
            call.respondError(status, "route_not_found", "Route not found")
        }

        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled server error", cause)
            call.respondError(
                HttpStatusCode.InternalServerError,
                "internal_server_error",
                "Internal server error",
            )
        }
    }
}

private suspend fun ApplicationCall.respondError(
    status: HttpStatusCode,
    code: String,
    message: String?,
) {
    respond(
        status,
        ApiErrorResponse(
            code = code,
            message = message ?: status.description,
        ),
    )
}

@Serializable
data class ApiErrorResponse(
    val code: String,
    val message: String,
)
