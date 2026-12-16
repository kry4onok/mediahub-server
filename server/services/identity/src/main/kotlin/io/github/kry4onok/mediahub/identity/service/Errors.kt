package io.github.kry4onok.mediahub.identity.service

import io.github.kry4onok.mediahub.identity.application.error.EmailAlreadyExistsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidCredentialsException
import io.github.kry4onok.mediahub.identity.application.error.InvalidDisplayNameException
import io.github.kry4onok.mediahub.identity.application.error.InvalidEmailException
import io.github.kry4onok.mediahub.identity.application.error.InvalidPasswordException
import io.github.kry4onok.mediahub.identity.application.error.UserNotFoundException
import io.github.kry4onok.mediahub.runtime.ApiError
import io.ktor.http.HttpStatusCode

fun identityError(cause: Throwable): ApiError? =
    when (cause) {
        is InvalidEmailException ->
            ApiError(
                HttpStatusCode.BadRequest,
                "invalid_email",
                cause.message ?: "Request failed",
            )
        is InvalidPasswordException ->
            ApiError(
                HttpStatusCode.BadRequest,
                "invalid_password",
                cause.message ?: "Request failed",
            )
        is InvalidDisplayNameException ->
            ApiError(
                HttpStatusCode.BadRequest,
                "invalid_display_name",
                cause.message ?: "Request failed",
            )
        is EmailAlreadyExistsException ->
            ApiError(
                HttpStatusCode.Conflict,
                "email_already_exists",
                cause.message ?: "Request failed",
            )
        is InvalidCredentialsException ->
            ApiError(
                HttpStatusCode.Unauthorized,
                "invalid_credentials",
                cause.message ?: "Request failed",
            )
        is UserNotFoundException ->
            ApiError(
                HttpStatusCode.NotFound,
                "user_not_found",
                cause.message ?: "Request failed",
            )
        else -> null
    }
