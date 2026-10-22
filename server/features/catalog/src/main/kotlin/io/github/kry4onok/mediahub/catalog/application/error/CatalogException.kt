package io.github.kry4onok.mediahub.catalog.application.error

sealed class CatalogException(
    message: String,
) : RuntimeException(message)

class InvalidMediaItemException(
    reason: String,
) : CatalogException(reason)

class MediaAlreadyExistsException :
    CatalogException("Media item with this provider and external id already exists")

class MediaNotFoundException :
    CatalogException("Media item not found")
