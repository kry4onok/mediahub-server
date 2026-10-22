package io.github.kry4onok.mediahub.identity.application.error

sealed class IdentityException(
    message: String,
) : RuntimeException(message)

class EmailAlreadyExistsException(
    email: String,
) : IdentityException("Email already exists: $email")

class InvalidEmailException :
    IdentityException("Invalid email")

class InvalidPasswordException(
    reason: String,
) : IdentityException(reason)

class InvalidDisplayNameException(
    reason: String,
) : IdentityException(reason)

class InvalidCredentialsException :
    IdentityException("Invalid email or password")

class UserNotFoundException :
    IdentityException("User not found")
