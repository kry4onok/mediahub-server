package io.github.kry4onok.mediahub.client.core.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Takes ownership of [transport]. Redirects and automatic retries are deliberately disabled. */
class ApiClient(
    val address: ServerAddress,
    private val transport: HttpClient,
    requestTimeoutMillis: Long = 12_000,
    private val token: () -> String?,
) : AutoCloseable {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val http =
        transport.config {
            expectSuccess = false
            followRedirects = false
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) {
                this.requestTimeoutMillis = requestTimeoutMillis
                connectTimeoutMillis = 5_000
                socketTimeoutMillis = requestTimeoutMillis
            }
        }

    suspend fun register(
        email: String,
        password: String,
        displayName: String,
    ): UserDto =
        execute {
            http.post(endpoint("identity", "register")) { jsonBody(RegisterRequest(email, password, displayName)) }.checked().body()
        }

    suspend fun login(
        email: String,
        password: String,
    ): AuthDto =
        execute {
            http.post(endpoint("identity", "login")) { jsonBody(LoginRequest(email, password)) }.checked().body()
        }

    suspend fun profile(): UserDto =
        execute {
            http.get(endpoint("identity", "me")) { authorize() }.checked().body()
        }

    suspend fun updateProfile(displayName: String): UserDto =
        execute {
            http
                .patch(endpoint("identity", "me")) {
                    authorize()
                    jsonBody(ProfileRequest(displayName))
                }.checked()
                .body()
        }

    suspend fun searchMedia(
        query: String,
        type: String?,
        limit: Int = 20,
        offset: Int = 0,
    ): List<MediaDto> =
        execute {
            http
                .get(endpoint("catalog", "items")) {
                    url {
                        if (query.isNotBlank()) parameters.append("query", query)
                        type?.let { parameters.append("type", it) }
                        parameters.append("limit", limit.toString())
                        parameters.append("offset", offset.toString())
                    }
                }.checked()
                .body()
        }

    suspend fun getMedia(id: String): MediaDto =
        execute {
            http.get(endpoint("catalog", "items", id)).checked().body()
        }

    suspend fun library(
        status: String? = null,
        minimumRating: Int? = null,
        limit: Int = 20,
        offset: Int = 0,
    ): List<LibraryEntryDto> =
        execute {
            http
                .get(endpoint("library", "items")) {
                    authorize()
                    url {
                        status?.let { parameters.append("status", it) }
                        minimumRating?.let { parameters.append("minimumRating", it.toString()) }
                        parameters.append("limit", limit.toString())
                        parameters.append("offset", offset.toString())
                    }
                }.checked()
                .body()
        }

    suspend fun getEntry(id: String): LibraryEntryDto =
        execute {
            http.get(endpoint("library", "items", id)) { authorize() }.checked().body()
        }

    suspend fun findEntryByMedia(mediaId: String): LibraryEntryDto? =
        try {
            execute { http.get(endpoint("library", "items", "by-media", mediaId)) { authorize() }.checked().body<LibraryEntryDto>() }
        } catch (failure: ApiFailure) {
            if (failure.status == 404 && failure.code == "library_entry_not_found") null else throw failure
        }

    suspend fun addEntry(mediaId: String): LibraryEntryDto =
        execute {
            http
                .post(endpoint("library", "items")) {
                    authorize()
                    jsonBody(AddEntryRequest(mediaId))
                }.checked()
                .body()
        }

    suspend fun updateEntry(
        id: String,
        request: EntryUpdateRequest,
    ): LibraryEntryDto =
        execute {
            http
                .patch(endpoint("library", "items", id)) {
                    authorize()
                    jsonBody(request)
                }.checked()
                .body()
        }

    suspend fun deleteEntry(id: String): Unit =
        execute {
            http.delete(endpoint("library", "items", id)) { authorize() }.checked()
            Unit
        }

    override fun close() {
        http.close()
        transport.close()
    }

    private fun endpoint(vararg segments: String): String =
        io.ktor.http
            .URLBuilder(address.origin)
            .apply { appendPathSegments("api", "v1", *segments, encodeSlash = true) }
            .buildString()

    private fun HttpRequestBuilder.authorize() {
        token()?.let { bearerAuth(it) }
    }

    private inline fun <reified T : Any> HttpRequestBuilder.jsonBody(value: T) {
        contentType(ContentType.Application.Json)
        setBody(value)
    }

    private suspend fun HttpResponse.checked(): HttpResponse {
        if (status.isSuccess()) return this
        val body = bodyAsText()
        val error =
            try {
                json.decodeFromString<ErrorDto>(body)
            } catch (_: SerializationException) {
                null
            }
        throw ApiFailure(status.value, error?.code ?: "http_${status.value}", error?.message)
    }

    private suspend fun <T> execute(block: suspend () -> T): T =
        try {
            block()
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: ApiFailure) {
            throw cause
        } catch (cause: HttpRequestTimeoutException) {
            throw ApiFailure(null, "network_timeout", cause = cause)
        } catch (cause: SerializationException) {
            throw ApiFailure(502, "invalid_response", cause = cause)
        } catch (cause: Exception) {
            val timeout =
                cause.message?.contains("timeout", ignoreCase = true) == true || cause::class.simpleName?.contains("Timeout") == true
            throw ApiFailure(null, if (timeout) "network_timeout" else "network_unavailable", cause = cause)
        }
}

@Serializable
private data class ErrorDto(
    val code: String,
    val message: String,
)
