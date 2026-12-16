package io.github.kry4onok.mediahub.library.application.error

sealed class LibraryException(
    message: String,
) : RuntimeException(message)

class InvalidLibraryEntryException(
    reason: String,
) : LibraryException(reason)

class LibraryEntryNotFoundException : LibraryException("Library entry not found")

class LibraryMediaNotFoundException : LibraryException("Catalog media item not found")

class MediaAlreadyInLibraryException : LibraryException("Media item is already in the user library")

class ConcurrentLibraryUpdateException : LibraryException("Library entry was changed by another request; reload it and retry")

class LibraryUserNotFoundException : RuntimeException("Authenticated user no longer exists")

class LibraryDependencyUnavailableException(
    service: String,
    cause: Throwable,
) : RuntimeException("$service is temporarily unavailable", cause)

class LibraryDependencyTimeoutException(
    service: String,
    cause: Throwable,
) : RuntimeException("$service response deadline exceeded", cause)
