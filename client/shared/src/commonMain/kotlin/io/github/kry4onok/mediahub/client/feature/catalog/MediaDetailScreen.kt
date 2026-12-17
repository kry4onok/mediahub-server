package io.github.kry4onok.mediahub.client.feature.catalog

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Loading
import io.github.kry4onok.mediahub.client.ui.components.MediaSymbol
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.Page
import io.github.kry4onok.mediahub.client.ui.components.ProgressButton
import io.github.kry4onok.mediahub.client.ui.components.libraryStatus
import io.github.kry4onok.mediahub.client.ui.components.mediaType
import io.github.kry4onok.mediahub.client.ui.components.rating

@Composable
fun MediaDetailScreen(
    vm: MediaDetailViewModel,
    revision: Long,
    back: () -> Unit,
    edit: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm, revision) { vm.load() }
    Page("Произведение", back) {
        state.media?.let { media ->
            MediaSymbol("catalog")
            Heading(media.title, "${mediaType(media.type)} · ${media.totalUnits} ${if (media.totalUnits == 1) "часть" else "частей"}")
            Text("Оценка сообщества", style = MaterialTheme.typography.titleMedium)
            Text("${rating(media.communityRating)} · оценок: ${media.ratingsCount}")
            Text("Внешняя оценка: ${rating(media.externalRating)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Личная оценка хранится отдельно от оценки сообщества", style = MaterialTheme.typography.bodySmall)
        }
        if (state.pending) Loading(if (state.loaded) "Проверяем медиатеку…" else "Загружаем произведение…")
        state.error?.let { Notice(it, error = true) }
        state.message?.let { Notice(it) }
        if (state.uncertain) {
            Notice("Результат добавления пока неизвестен. Проверим запись на сервере перед повтором")
            ProgressButton("Проверить изменения", state.pending) { vm.reconcile() }
        } else if (state.loaded) {
            val entry = state.entry
            if (entry != null) {
                Text("В медиатеке · ${libraryStatus(entry.status)}", style = MaterialTheme.typography.titleMedium)
                Text("Прогресс: ${entry.progress} из ${state.media?.totalUnits} · ваша оценка: ${entry.rating ?: "нет"}")
                ProgressButton("Изменить прогресс и оценку", state.pending) { edit(entry.id) }
            } else {
                ProgressButton("Добавить в медиатеку", state.pending) { vm.add() }
            }
        }
        if (state.error != null &&
            !state.uncertain
        ) {
            TextButton(onClick = { vm.load() }, enabled = !state.pending) { Text("Повторить загрузку") }
        }
    }
}
