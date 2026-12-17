package io.github.kry4onok.mediahub.client.feature.auth

object AuthValidation {
    fun email(value: String): String? =
        if (Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(value.trim())) null else "Укажите email, например name@example.com"

    fun password(value: String): String? =
        when {
            value.length < 8 -> "Не менее 8 символов"
            value.encodeToByteArray().size > 72 -> "Не более 72 байт UTF-8 (кириллица занимает больше одного байта)"
            else -> null
        }

    fun name(value: String): String? {
        val text = value.trim()
        var points = 0
        var index = 0
        while (index < text.length) {
            val first = text[index++]
            if (first.isHighSurrogate() && index < text.length && text[index].isLowSurrogate()) index++
            points++
        }
        return if (points in 2..50) null else "Имя должно содержать от 2 до 50 символов"
    }
}
