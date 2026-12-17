package io.github.kry4onok.mediahub.client.feature.profile

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kry4onok.mediahub.client.core.network.UserDto
import io.github.kry4onok.mediahub.client.ui.components.Confirm
import io.github.kry4onok.mediahub.client.ui.components.FormField
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.Page
import io.github.kry4onok.mediahub.client.ui.components.ProgressButton

@Composable
fun ProfileScreen(
    vm: ProfileViewModel,
    user: UserDto,
    origin: String,
    settings: () -> Unit,
    logout: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    Page("Профиль") {
        Heading("Личное пространство", user.email)
        FormField(state.name, vm::name, "Имя", state.nameError, enabled = !state.pending)
        state.error?.let { Notice(it, error = true) }
        state.message?.let { Notice(it) }
        if (state.uncertain) {
            Notice("Ответ о сохранении потерян. Сначала проверим имя на сервере")
            ProgressButton("Проверить изменения", state.pending) { vm.reconcile() }
        } else {
            ProgressButton("Сохранить имя", state.pending, state.name.trim() != user.displayName) { vm.save() }
        }
        Text("Подключение: $origin")
        TextButton(onClick = settings, enabled = !state.pending) { Text("Настройки подключения") }
        TextButton(onClick = { confirmLogout = true }, enabled = !state.pending) { Text("Выйти из аккаунта") }
    }
    if (confirmLogout) {
        Confirm("Выйти из аккаунта?", "Медиатека останется на сервере. Для доступа потребуется снова войти", "Выйти", {
            confirmLogout =
                false
            ; logout()
        }, { confirmLogout = false })
    }
}
