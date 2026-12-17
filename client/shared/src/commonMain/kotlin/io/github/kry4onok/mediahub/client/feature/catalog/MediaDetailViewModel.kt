package io.github.kry4onok.mediahub.client.feature.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.ApiFailure
import io.github.kry4onok.mediahub.client.core.network.LibraryEntryDto
import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import io.github.kry4onok.mediahub.client.feature.library.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MediaDetailState(
    val media: MediaDto? = null,
    val entry: LibraryEntryDto? = null,
    val loaded: Boolean = false,
    val pending: Boolean = false,
    val uncertain: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class MediaDetailViewModel(
    private val id: String,
    private val catalog: CatalogRepository,
    private val library: LibraryRepository,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(MediaDetailState())
    val state = mutable.asStateFlow()

    fun load(): Job? {
        if (state.value.pending || state.value.uncertain) return null
        mutable.update { it.copy(pending = true, error = null) }
        return work.launch {
            try {
                coroutineScope {
                    val media = async { catalog.media(id, refresh = true) }
                    val entry = async { library.byMedia(id) }
                    val loadedMedia = media.await()
                    val loadedEntry = entry.await()
                    mutable.update { it.copy(media = loadedMedia, entry = loadedEntry, loaded = true) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.safeMessage()) }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }

    fun add(): Job? {
        if (state.value.pending || state.value.uncertain || !state.value.loaded || state.value.entry != null) return null
        mutable.update { it.copy(pending = true, error = null, message = null) }
        return work.launch {
            try {
                val entry = library.add(id)
                mutable.update { it.copy(entry = entry, message = "Добавлено в медиатеку") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update {
                    it.copy(
                        error = failure.safeMessage(),
                        uncertain =
                            (failure as? ApiFailure)?.let { error -> error.resultMayBeUnknown || error.status == 409 } == true,
                    )
                }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }

    fun reconcile(): Job? {
        if (state.value.pending || !state.value.uncertain) return null
        mutable.update { it.copy(pending = true, error = null) }
        return work.launch {
            try {
                val entry = library.byMedia(id)
                if (entry != null) library.changed()
                mutable.update {
                    it.copy(
                        entry = entry,
                        uncertain = false,
                        message =
                            if (entry !=
                                null
                            ) {
                                "Сервер подтвердил запись в медиатеке"
                            } else {
                                "Записи на сервере нет. Можно добавить её ещё раз"
                            },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.safeMessage()) }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }
}
