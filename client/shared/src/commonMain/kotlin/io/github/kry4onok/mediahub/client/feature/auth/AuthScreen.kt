package io.github.kry4onok.mediahub.client.feature.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kry4onok.mediahub.client.ui.components.FormField
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.Page
import io.github.kry4onok.mediahub.client.ui.components.ProgressButton

@Composable
fun AuthScreen(
    vm: AuthViewModel,
    origin: String,
    sessionError: String?,
    settings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Page("MediaHub", actions = { TextButton(onClick = settings, enabled = !state.pending) { Text("Сервер") } }) {
        Spacer(Modifier.height(8.dp))
        Heading(
            if (state.registering) "Ваша следующая история" else "Рады видеть вас",
            if (state.registering) {
                "Создайте аккаунт, чтобы собрать фильмы, сериалы и аниме в одном месте"
            } else {
                "Войдите, чтобы продолжить свою медиатеку"
            },
        )
        if (sessionError != null) Notice(sessionError, error = true)
        if (state.registering) FormField(state.name, vm::name, "Имя", state.nameError, enabled = !state.pending)
        FormField(state.email, vm::email, "Email", state.emailError, enabled = !state.pending, keyboard = KeyboardType.Email)
        FormField(
            state.password,
            vm::password,
            "Пароль",
            state.passwordError,
            if (state.registering) "От 8 символов, до 72 байт UTF-8" else null,
            enabled = !state.pending,
            keyboard = KeyboardType.Password,
            password = true,
        )
        state.error?.let { Notice(it, error = true) }
        if (state.recovery == AuthRecovery.NONE) {
            ProgressButton(if (state.registering) "Создать аккаунт" else "Войти", state.pending) { vm.submit() }
            TextButton(onClick = {
                vm.mode(!state.registering)
            }, enabled = !state.pending) { Text(if (state.registering) "Уже есть аккаунт? Войти" else "Создать аккаунт") }
        } else {
            ProgressButton("Войти с этими данными", state.pending) { vm.loginExisting() }
        }
        TextButton(onClick = settings, enabled = !state.pending) { Text("Подключение: $origin") }
    }
}
