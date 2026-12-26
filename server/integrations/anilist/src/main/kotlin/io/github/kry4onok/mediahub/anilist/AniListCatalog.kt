package io.github.kry4onok.mediahub.anilist

import io.github.kry4onok.mediahub.catalog.application.error.InvalidMediaItemException
import io.github.kry4onok.mediahub.catalog.domain.MediaType
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalog
import io.github.kry4onok.mediahub.catalog.port.ExternalCatalogFailure
import io.github.kry4onok.mediahub.catalog.port.ExternalMedia
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AniListCatalog(
    private val http: HttpClient,
) : ExternalCatalog {
    override suspend fun search(
        query: String,
        type: MediaType,
    ): List<ExternalMedia> {
        validate(type)
        if (query.trim().length !in 2..100) throw InvalidMediaItemException("Search must contain 2 to 100 characters")
        val data =
            request(
                "query (\$search: String!) { Page(perPage: 20) { media(search: \$search, type: ANIME, isAdult: false) { $fields } } }",
                buildJsonObject { put("search", query.trim()) },
            )
        return try {
            data
                .getValue("Page")
                .jsonObject
                .getValue("media")
                .jsonArray
                .take(20)
                .map(::item)
        } catch (_: Exception) {
            throw ExternalCatalogFailure("provider_unavailable")
        }
    }

    override suspend fun fetch(
        externalId: String,
        type: MediaType,
    ): ExternalMedia {
        validate(type)
        val id = externalId.toIntOrNull()?.takeIf { it > 0 } ?: throw InvalidMediaItemException("Invalid AniList id")
        val data =
            request(
                "query (\$id: Int!) { Media(id: \$id, type: ANIME, isAdult: false) { $fields } }",
                buildJsonObject { put("id", id) },
            )
        val media = data["Media"]?.takeUnless { it is JsonNull } ?: throw ExternalCatalogFailure("provider_not_found")
        val result = item(media)
        if (result.externalId != id.toString()) throw ExternalCatalogFailure("provider_unavailable")
        return result
    }

    private fun validate(type: MediaType) {
        if (type != MediaType.ANIME) throw InvalidMediaItemException("AniList supports anime")
    }

    private suspend fun request(
        query: String,
        variables: JsonObject,
    ): JsonObject =
        try {
            withTimeout(4_000) {
                val response =
                    http.post("https://graphql.anilist.co") {
                        contentType(ContentType.Application.Json)
                        setBody(
                            buildJsonObject {
                                put("query", query)
                                put("variables", variables)
                            }.toString(),
                        )
                    }
                if (!response.status.isSuccess()) throw ExternalCatalogFailure("provider_unavailable")
                val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
                if (json["errors"]?.jsonArray?.isNotEmpty() == true) throw ExternalCatalogFailure("provider_unavailable")
                json.getValue("data").jsonObject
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

    private fun item(element: JsonElement): ExternalMedia =
        try {
            val json = element.jsonObject
            val id =
                json["id"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                    ?: throw ExternalCatalogFailure("provider_unavailable")
            val title = json.getValue("title").jsonObject
            val name =
                sequenceOf("english", "romaji", "native")
                    .mapNotNull { title[it]?.jsonPrimitive?.contentOrNull }
                    .firstOrNull { it.isNotBlank() } ?: throw ExternalCatalogFailure("provider_unavailable")
            val score = json["averageScore"]?.jsonPrimitive?.doubleOrNull
            ExternalMedia(
                "ANILIST",
                id.toString(),
                MediaType.ANIME,
                name,
                json["episodes"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                score?.takeIf { it in 0.0..100.0 }?.div(10),
            )
        } catch (_: Exception) {
            throw ExternalCatalogFailure("provider_unavailable")
        }

    private val fields = "id title { english romaji native } episodes averageScore"
}
