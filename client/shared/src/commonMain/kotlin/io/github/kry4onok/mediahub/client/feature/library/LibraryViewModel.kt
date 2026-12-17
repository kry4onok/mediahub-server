package io.github.kry4onok.mediahub.client.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.LibraryEntryDto
import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryRow(
    val entry: LibraryEntryDto,
    val media: MediaDto? = null,
    val error: String? = null,
)

data class LibraryState(
    val status: String? = null,
    val minimumRating: Int? = null,
    val rows: List<LibraryRow> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
)

class LibraryViewModel(
    private val library: LibraryRepository,
    private val catalog: CatalogRepository,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(LibraryState())
    val state = mutable.asStateFlow()
    private var request: Job? = null
    private var generation = 0L
    private var offset = 0

    fun filter(status: String?) {
        mutable.update { it.copy(status = status) }
        reload()
    }

    fun minimumRating(value: Int?) {
        if (value != null && value !in 1..10) return
        mutable.update { it.copy(minimumRating = value) }
        reload()
    }

    fun reload() = load(false)

    fun loadMore() {
        if (!state.value.loading && !state.value.loadingMore && state.value.hasMore) load(true)
    }

    private fun load(more: Boolean) {
        request?.cancel()
        val current = ++generation
        val status = state.value.status
        val minimumRating = state.value.minimumRating
        if (!more) {
            offset = 0
            catalog.clearCache()
        }
        mutable.update { it.copy(loading = !more, loadingMore = more, error = null) }
        request =
            work.launch {
                try {
                    val page = library.list(status, offset, minimumRating)
                    val rows =
                        coroutineScope {
                            page
                                .map { entry ->
                                    async {
                                        try {
                                            LibraryRow(entry, catalog.media(entry.mediaId))
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            LibraryRow(entry, error = failure.safeMessage())
                                        }
                                    }
                                }.awaitAll()
                        }
                    if (current == generation) {
                        offset += page.size
                        mutable.update {
                            it.copy(
                                rows = (if (more) it.rows + rows else rows).distinctBy { row -> row.entry.id },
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
