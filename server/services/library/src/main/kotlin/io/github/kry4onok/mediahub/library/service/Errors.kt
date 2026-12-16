package io.github.kry4onok.mediahub.library.service

import io.github.kry4onok.mediahub.library.application.error.ConcurrentLibraryUpdateException
import io.github.kry4onok.mediahub.library.application.error.InvalidLibraryEntryException
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyTimeoutException
import io.github.kry4onok.mediahub.library.application.error.LibraryDependencyUnavailableException
import io.github.kry4onok.mediahub.library.application.error.LibraryEntryNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryMediaNotFoundException
import io.github.kry4onok.mediahub.library.application.error.LibraryUserNotFoundException
import io.github.kry4onok.mediahub.library.application.error.MediaAlreadyInLibraryException
import io.github.kry4onok.mediahub.runtime.ApiError
import io.ktor.http.HttpStatusCode

fun libraryError(cause: Throwable): ApiError? =
    when (cause) {
        is InvalidLibraryEntryException ->
            ApiError(
                HttpStatusCode.BadRequest,
                "invalid_library_entry",
                cause.message ?: "Request failed",
            )
        is LibraryEntryNotFoundException ->
            ApiError(
                HttpStatusCode.NotFound,
                "library_entry_not_found",
                cause.message ?: "Request failed",
            )
        is LibraryMediaNotFoundException ->
            ApiError(
                HttpStatusCode.NotFound,
                "media_not_found",
                cause.message ?: "Request failed",
            )
        is MediaAlreadyInLibraryException ->
            ApiError(
                HttpStatusCode.Conflict,
                "media_already_in_library",
                cause.message ?: "Request failed",
            )
        is ConcurrentLibraryUpdateException ->
            ApiError(
                HttpStatusCode.Conflict,
                "concurrent_library_update",
                cause.message ?: "Request failed",
            )
        is LibraryUserNotFoundException ->
            ApiError(
                HttpStatusCode.Unauthorized,
                "unauthorized",
                cause.message ?: "Request failed",
            )
        is LibraryDependencyUnavailableException ->
            ApiError(
                HttpStatusCode.ServiceUnavailable,
                "dependency_unavailable",
                cause.message ?: "Request failed",
            )
        is LibraryDependencyTimeoutException ->
            ApiError(
                HttpStatusCode.GatewayTimeout,
                "dependency_timeout",
                cause.message ?: "Request failed",
            )
        else -> null
    }
