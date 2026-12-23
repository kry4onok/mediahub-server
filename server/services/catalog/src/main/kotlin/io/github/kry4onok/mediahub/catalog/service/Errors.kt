package io.github.kry4onok.mediahub.catalog.service

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.application.error.MediaAlreadyExistsException
import io.github.kry4onok.mediahub.catalog.application.error.MediaNotFoundException
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.github.kry4onok.mediahub.runtime.ApiError
import io.ktor.http.HttpStatusCode

fun catalogError(cause: Throwable): ApiError? =
    when (cause) {
        is InvalidMediaItemException ->
            ApiError(
                HttpStatusCode.BadRequest,
                "invalid_media_item",
                cause.message ?: "Request failed",
            )
        is MediaAlreadyExistsException ->
            ApiError(
                HttpStatusCode.Conflict,
                "media_already_exists",
                cause.message ?: "Request failed",
            )
        is MediaNotFoundException ->
            ApiError(
                HttpStatusCode.NotFound,
                "media_not_found",
                cause.message ?: "Request failed",
            )
        is ExternalCatalogFailure ->
            ApiError(
                when (cause.code) {
                    "provider_timeout" -> HttpStatusCode.GatewayTimeout
                    "provider_not_found" -> HttpStatusCode.NotFound
                    else -> HttpStatusCode.ServiceUnavailable
                },
                cause.code,
                cause.message ?: "Provider unavailable",
            )
        else -> null
    }
