package io.github.kry4onok.mediahub.client.core.network

import io.ktor.http.Url

/** An origin only: credentials, paths and query strings never become part of a session key. */
@ConsistentCopyVisibility
data class ServerAddress private constructor(
    val origin: String,
) {
    companion object {
        fun parse(input: String): ServerAddress {
            val value = input.trim()
            require(value.startsWith("http://", true) || value.startsWith("https://", true)) {
                "Укажите адрес, начиная с http:// или https://"
            }
            val url =
                try {
                    Url(value)
                } catch (_: Exception) {
                    throw IllegalArgumentException("Проверьте адрес сервера")
                }
            require(url.host.isNotBlank() && url.host.none(Char::isWhitespace)) { "Укажите имя сервера" }
            require(url.user == null && url.password == null) { "Адрес не должен содержать логин или пароль" }
            require(url.encodedPath in listOf("", "/") && url.parameters.isEmpty() && url.fragment.isEmpty()) {
                "Укажите адрес сервера без пути, параметров и фрагмента"
            }
            val host = url.host.lowercase().let { if (':' in it) "[$it]" else it }
            val port = if (url.port == url.protocol.defaultPort) "" else ":${url.port}"
            return ServerAddress("${url.protocol.name.lowercase()}://$host$port")
        }
    }
}
