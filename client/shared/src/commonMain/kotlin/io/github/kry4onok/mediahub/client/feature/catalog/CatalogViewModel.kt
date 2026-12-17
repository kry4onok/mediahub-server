package io.github.kry4onok.mediahub.client.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogState(
    val query: String = "",
    val type: String? = null,
    val items: List<MediaDto> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
)

class CatalogViewModel(
    private val repository: CatalogRepository,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(CatalogState())
    val state = mutable.asStateFlow()
    private var request: Job? = null
    private var generation = 0L
    private var offset = 0

    fun search(query: String) {
        mutable.update { it.copy(query = query) }
        load(false, 300)
    }

    fun filter(type: String?) {
        mutable.update { it.copy(type = type) }
        load(false, 0)
    }

    fun reload() = load(false, 0)

    fun loadMore() {
        if (!state.value.loading && !state.value.loadingMore && state.value.hasMore) load(true, 0)
    }

    private fun load(
        more: Boolean,
        debounce: Long,
    ) {
        request?.cancel()
        val current = ++generation
        val query = state.value.query
        val type = state.value.type
        if (!more) offset = 0
        mutable.update { it.copy(loading = !more, loadingMore = more, error = null, items = if (more) it.items else emptyList()) }
        request =
            work.launch {
                try {
                    delay(debounce)
                    val page = repository.search(query, type, offset)
                    if (current == generation) {
                        offset += page.size
                        mutable.update {
                            it.copy(
                                items = (if (more) it.items + page else page).distinctBy(MediaDto::id),
                                hasMore =
                                    page.size == 20,
                            )
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (current == generation) mutable.update { it.copy(error = failure.safeMessage()) }
                } finally {
                    if (current == generation) mutable.update { it.copy(loading = false, loadingMore = false) }
                }
            }
    }
}
