package io.github.kry4onok.mediahub.identity.port

class UserEmailConflictException(
    cause: Throwable? = null,
) : RuntimeException("User email conflicts with an existing record", cause)
