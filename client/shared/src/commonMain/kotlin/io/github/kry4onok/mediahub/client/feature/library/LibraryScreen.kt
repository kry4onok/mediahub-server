package io.github.kry4onok.mediahub.client.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kry4onok.mediahub.client.ui.components.ChoiceChips
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Loading
import io.github.kry4onok.mediahub.client.ui.components.MediaCard
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.ScreenFrame
import io.github.kry4onok.mediahub.client.ui.components.libraryStatus

@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    revision: Long,
    edit: (String) -> Unit,
    catalog: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm, revision) { vm.reload() }
    ScreenFrame("Медиатека", actions = {
        TextButton(onClick = vm::reload, enabled = !state.loading && !state.loadingMore) { Text("Обновить") }
    }) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Heading("Ваша коллекция", "Возвращайтесь к любимым историям с того места, где остановились") }
            item { ChoiceChips(listOf(null to "Всё") + libraryStatuses.map { it to libraryStatus(it) }, state.status, vm::filter) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Минимальная личная оценка")
                    ChoiceChips(
                        listOf(null to "Любая") +
                            (1..10).map {
                                it.toString() to "$it+"
                            },
                        state.minimumRating?.toString(),
                        { vm.minimumRating(it?.toInt()) },
                    )
                }
            }
            if (state.loading) item { Loading("Загружаем медиатеку…") }
            state.error?.let { error -> item { Notice(error, true, "Повторить", vm::reload) } }
            if (!state.loading && state.error == null && state.rows.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Heading(
                            if (state.status ==
                                null
                            ) {
                                "Начните свою коллекцию"
                            } else {
                                "Здесь пока пусто"
                            },
                            "Найдите произведение в каталоге и добавьте его в медиатеку",
                        )
                        TextButton(onClick = catalog) { Text("Открыть каталог") }
                    }
                }
            }
            if (!state.loading) {
                items(state.rows, key = { it.entry.id }) { row ->
                    val media = row.media
                    if (media != null) {
                        MediaCard(media, { edit(row.entry.id) }) {
                            Text("${libraryStatus(row.entry.status)} · ${row.entry.progress} из ${media.totalUnits}")
                            Text("Ваша оценка: ${row.entry.rating ?: "пока нет"}")
                        }
                    } else {
                        Notice(
                            "${libraryStatus(row.entry.status)} · прогресс: ${row.entry.progress} · " +
                                "ваша оценка: ${row.entry.rating ?: "нет"}. ${row.error.orEmpty()}",
                            true,
                            "Открыть запись",
                        ) { edit(row.entry.id) }
                    }
                }
            }
            if (state.hasMore &&
                !state.loading
            ) {
                item { TextButton(onClick = vm::loadMore, enabled = !state.loadingMore) { Text("Показать ещё") } }
            }
            if (state.loadingMore) item { Loading() }
        }
    }
}
