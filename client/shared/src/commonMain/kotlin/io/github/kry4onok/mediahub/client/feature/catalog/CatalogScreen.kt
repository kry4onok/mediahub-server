package io.github.kry4onok.mediahub.client.feature.catalog

import androidx.compose.foundation.layout.Arrangement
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
import io.github.kry4onok.mediahub.client.ui.components.FormField
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Loading
import io.github.kry4onok.mediahub.client.ui.components.MediaCard
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.ScreenFrame

@Composable
fun CatalogScreen(
    vm: CatalogViewModel,
    open: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.reload() }
    ScreenFrame("Каталог", actions = {
        TextButton(onClick = vm::reload, enabled = !state.loading && !state.loadingMore) { Text("Обновить") }
    }) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Heading("Найдите свою историю", "Фильмы, сериалы и аниме — с вашим прогрессом и оценками") }
            item { FormField(state.query, vm::search, "Поиск по названию") }
            item {
                ChoiceChips(
                    listOf(null to "Всё", "MOVIE" to "Фильмы", "SERIES" to "Сериалы", "ANIME" to "Аниме"),
                    state.type,
                    vm::filter,
                )
            }
            if (state.loading) item { Loading("Ищем в каталоге…") }
            state.error?.let { error -> item { Notice(error, true, "Повторить", if (state.items.isEmpty()) vm::reload else vm::loadMore) } }
            if (!state.loading &&
                state.error == null &&
                state.items.isEmpty()
            ) {
                item { Heading("Ничего не найдено", "Попробуйте другое название или измените фильтр") }
            }
            items(state.items, key = { it.id }) { media -> MediaCard(media, { open(media.id) }) }
            if (state.hasMore &&
                !state.loading
            ) {
                item { TextButton(onClick = vm::loadMore, enabled = !state.loadingMore) { Text("Показать ещё") } }
            }
            if (state.loadingMore) item { Loading() }
        }
    }
}
