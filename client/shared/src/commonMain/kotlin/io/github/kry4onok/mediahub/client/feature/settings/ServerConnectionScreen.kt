package io.github.kry4onok.mediahub.client.feature.settings

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kry4onok.mediahub.client.ui.components.Confirm
import io.github.kry4onok.mediahub.client.ui.components.FormField
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.Page
import io.github.kry4onok.mediahub.client.ui.components.ProgressButton

@Composable
fun ServerConnectionScreen(
    vm: ServerConnectionViewModel,
    back: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Page("Подключение", if (state.pending) null else back) {
        Heading("Адрес сервера", "Проверьте подключение, если каталог не загружается")
        FormField(
            state.address,
            vm::address,
            "Адрес сервера",
            state.addressError,
            "Только адрес и порт, без /api и логина",
            !state.pending,
            KeyboardType.Uri,
        )
        state.error?.let { Notice(it, error = true) }
        state.message?.let { Notice(it) }
        ProgressButton("Проверить соединение", state.pending) { vm.check() }
        TextButton(onClick = vm::save, enabled = !state.pending) { Text("Использовать этот сервер") }
        Text("При смене сервера текущая сессия завершается. Ваша медиатека хранится на выбранном сервере")
    }
    if (state.confirmChange) {
        Confirm(
            "Сменить сервер?",
            "Текущая сессия завершится. На новом сервере потребуется войти заново",
            "Сменить сервер",
            vm::confirmChange,
            vm::cancelChange,
        )
    }
}
