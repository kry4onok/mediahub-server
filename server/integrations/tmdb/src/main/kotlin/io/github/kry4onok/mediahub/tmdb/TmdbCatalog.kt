package io.github.kry4onok.mediahub.tmdb

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.github.kry4onok.mediahub.catalog.port.ExternalMedia
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class TmdbCatalog(
    private val http: HttpClient,
    private val token: String?,
) : ExternalCatalog {
    override suspend fun search(
        query: String,
        type: MediaType,
    ): List<ExternalMedia> {
        val kind = kind(type)
        if (query.trim().length !in 2..100) throw InvalidMediaItemException("Search must contain 2 to 100 characters")
        val data = request("search/$kind", query.trim())
        return try {
            data
                .getValue("results")
                .jsonArray
                .take(20)
                .map { item(it, type, false) }
        } catch (_: Exception) {
            throw ExternalCatalogFailure("provider_unavailable")
        }
    }

    override suspend fun fetch(
        externalId: String,
        type: MediaType,
    ): ExternalMedia {
        val kind = kind(type)
        val id =
            externalId.removePrefix("$kind:").toIntOrNull()?.takeIf { it > 0 }
                ?: throw InvalidMediaItemException("Invalid TMDB id")
        val result = item(request("$kind/$id"), type, true)
        if (result.externalId != "$kind:$id") throw ExternalCatalogFailure("provider_unavailable")
        return result
    }

    private fun kind(type: MediaType) =
        when (type) {
            MediaType.MOVIE -> "movie"
            MediaType.SERIES -> "tv"
            else -> throw InvalidMediaItemException("TMDB supports movies and series")
        }

    private suspend fun request(
        path: String,
        query: String? = null,
    ): JsonObject {
        val credential = token?.takeIf { it.isNotBlank() } ?: throw ExternalCatalogFailure("provider_not_configured")
        return try {
            withTimeout(4_000) {
                val response =
                    http.get("https://api.themoviedb.org/3/$path") {
                        bearerAuth(credential)
                        url {
                            parameters.append("language", "ru-RU")
                            query?.let { parameters.append("query", it) }
                        }
                    }
                if (response.status.value == 404) throw ExternalCatalogFailure("provider_not_found")
                if (!response.status.isSuccess()) throw ExternalCatalogFailure("provider_unavailable")
                Json.parseToJsonElement(response.bodyAsText()).jsonObject
            }
        } catch (timeout: TimeoutCancellationException) {
            throw ExternalCatalogFailure("provider_timeout")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ExternalCatalogFailure) {
            throw failure
        } catch (_: Exception) {
            throw ExternalCatalogFailure("provider_unavailable")
        }
    }

    private fun item(
        element: JsonElement,
        type: MediaType,
        details: Boolean,
    ): ExternalMedia =
        try {
            val json = element.jsonObject
            val id =
                json["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                    ?: throw ExternalCatalogFailure("provider_unavailable")
            val name =
                json[if (type == MediaType.MOVIE) "title" else "name"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: throw ExternalCatalogFailure("provider_unavailable")
            ExternalMedia(
                "TMDB",
                "${kind(type)}:$id",
                type,
                name,
                if (type ==
                    MediaType.MOVIE
                ) {
                    1
                } else if (details) {
                    json["number_of_episodes"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                } else {
                    null
                },
                json["vote_average"]?.jsonPrimitive?.doubleOrNull?.takeIf { it in 0.0..10.0 },
            )
        } catch (_: Exception) {
            throw ExternalCatalogFailure("provider_unavailable")
        }
}
