package io.github.kry4onok.mediahub.client.core.network

class ApiFailure(
    val status: Int?,
    val code: String,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(code, cause) {
    /** A transport failure or server error can hide a committed mutation. Read before retrying. */
    val resultMayBeUnknown: Boolean get() = status == null || status >= 500

    val userMessage: String get() =
        when {
            status == 401 -> "Войдите снова: сессия завершилась"
            status == 409 -> "Данные уже изменились. Обновите их перед сохранением"
            status == 404 -> "Запись не найдена"
            code == "network_timeout" -> "Сервер не ответил вовремя. Проверьте соединение"
            status == 503 || status == 504 -> "Сервис временно недоступен. Попробуйте позже"
            status == null -> "Не удалось связаться с сервером. Проверьте соединение и адрес"
            status in 400..499 -> "Проверьте введённые данные"
            else -> "Не удалось выполнить действие. Попробуйте позже"
        }

    override fun toString(): String = "ApiFailure(status=$status, code=$code)"
}
