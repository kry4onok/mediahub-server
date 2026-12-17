package io.github.kry4onok.mediahub.client.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.ApiFailure
import io.github.kry4onok.mediahub.client.core.network.EntryUpdateRequest
import io.github.kry4onok.mediahub.client.core.network.LibraryEntryDto
import io.github.kry4onok.mediahub.client.core.network.MediaDto
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EntryDraft(
    val status: String = "PLANNED",
    val progress: String = "0",
    val rating: String = "",
)

data class EntryEditorState(
    val base: LibraryEntryDto? = null,
    val media: MediaDto? = null,
    val draft: EntryDraft = EntryDraft(),
    val loading: Boolean = false,
    val pending: Boolean = false,
    val uncertain: Boolean = false,
    val conflict: Boolean = false,
    val deleted: Boolean = false,
    val deleteDialog: Boolean = false,
    val progressError: String? = null,
    val ratingError: String? = null,
    val error: String? = null,
    val message: String? = null,
) {
    val hasChanges: Boolean get() = base?.let { draft != it.draft() } ?: false
}

private fun LibraryEntryDto.draft() = EntryDraft(status, progress.toString(), rating?.toString().orEmpty())

class EntryEditorViewModel(
    private val id: String,
    private val catalog: CatalogRepository,
    private val library: LibraryRepository,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(EntryEditorState())
    val state = mutable.asStateFlow()
    private var sent: EntryUpdateRequest? = null
    private var deleting = false
    private val editable: Boolean get() = !state.value.pending && !state.value.loading && !state.value.deleted

    fun load(): Job? {
        if (!editable || state.value.uncertain || state.value.conflict) return null
        mutable.update { it.copy(loading = true, error = null) }
        return work.launch {
            try {
                val entry = library.entry(id)
                val media = catalog.media(entry.mediaId)
                mutable.update { it.copy(base = entry, media = media, draft = entry.draft()) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.safeMessage()) }
            } finally {
                mutable.update { it.copy(loading = false) }
            }
        }
    }

    fun rating(value: String) {
        if (editable) mutable.update { it.copy(draft = it.draft.copy(rating = value), ratingError = null, message = null) }
    }

    fun progress(value: String) {
        if (!editable) return
        mutable.update {
            val number = value.toIntOrNull()
            val total = it.media?.totalUnits
            val status =
                when {
                    number == null || total == null || number !in 0..total -> it.draft.status
                    number == total -> "COMPLETED"
                    number > 0 && it.draft.status == "PLANNED" -> "IN_PROGRESS"
                    number < total && it.draft.status == "COMPLETED" -> "IN_PROGRESS"
                    else -> it.draft.status
                }
            it.copy(draft = it.draft.copy(progress = value, status = status), progressError = null, message = null)
        }
    }

    fun status(value: String) {
        if (!editable || value !in libraryStatuses) return
        mutable.update {
            it.copy(
                draft =
                    it.draft.copy(
                        status = value,
                        progress =
                            when (value) {
                                "PLANNED" -> "0"
                                "COMPLETED" ->
                                    it.media?.totalUnits?.toString()
                                        ?: it.draft.progress
                                ; else -> it.draft.progress
                            },
                    ),
                progressError = null,
                message = null,
            )
        }
    }

    fun save(): Job? {
        val current = state.value
        val base = current.base ?: return null
        val media = current.media ?: return null
        if (!editable || current.uncertain || current.conflict || !current.hasChanges) return null
        val progress = current.draft.progress.toIntOrNull()
        val rating =
            current.draft.rating
                .takeIf { it.isNotBlank() }
                ?.toIntOrNull()
        val progressError = if (progress == null || progress !in 0..media.totalUnits) "Укажите число от 0 до ${media.totalUnits}" else null
        val ratingError =
            if (current.draft.rating.isNotBlank() &&
                (rating == null || rating !in 1..10)
            ) {
                "Оценка — от 1 до 10; оставьте пустым, чтобы убрать"
            } else {
                null
            }
        mutable.update { it.copy(progressError = progressError, ratingError = ratingError, message = null) }
        if (progressError != null || ratingError != null) return null
        val request =
            EntryUpdateRequest(
                version = base.version,
                status = current.draft.status.takeIf { it != base.status },
                progress = progress.takeIf { it != base.progress },
                rating = rating.takeIf { it != base.rating },
                clearRating = current.draft.rating.isBlank() && base.rating != null,
            )
        sent = request
        deleting = false
        mutable.update { it.copy(pending = true, error = null) }
        return work.launch {
            try {
                val saved = library.update(id, request)
                mutable.update { it.copy(base = saved, draft = saved.draft(), message = "Изменения сохранены") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update {
                    it.copy(
                        error = failure.safeMessage(),
                        conflict = (failure as? ApiFailure)?.status == 409,
                        uncertain =
                            (failure as? ApiFailure)?.resultMayBeUnknown == true,
                    )
                }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }

    fun requestDelete() {
        if (editable &&
            state.value.base != null &&
            !state.value.uncertain &&
            !state.value.conflict
        ) {
            mutable.update { it.copy(deleteDialog = true) }
        }
    }

    fun cancelDelete() {
        mutable.update { it.copy(deleteDialog = false) }
    }

    fun confirmDelete(): Job? {
        if (!editable || !state.value.deleteDialog || state.value.uncertain || state.value.conflict) return null
        deleting = true
        mutable.update { it.copy(pending = true, deleteDialog = false, error = null, message = null) }
        return work.launch {
            try {
                library.delete(id)
                mutable.update { it.copy(deleted = true, message = "Запись удалена из медиатеки") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update {
                    it.copy(
                        error = failure.safeMessage(),
                        uncertain =
                            (failure as? ApiFailure)?.resultMayBeUnknown == true,
                        conflict = (failure as? ApiFailure)?.status == 409,
                    )
                }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }

    fun reconcile(): Job? {
        if (!editable || (!state.value.uncertain && !state.value.conflict)) return null
        mutable.update { it.copy(pending = true, error = null) }
        return work.launch {
            try {
                val fresh = library.entry(id)
                val before = state.value
                val old =
                    before.base?.draft() ?: fresh.draft()
                val draft = before.draft
                val server = fresh.draft()
                val merged =
                    EntryDraft(
                        if (draft.status != old.status) draft.status else server.status,
                        if (draft.progress != old.progress) draft.progress else server.progress,
                        if (draft.rating != old.rating) draft.rating else server.rating,
                    )
                val confirmed = !deleting && sent?.matches(fresh) == true && !before.conflict
                library.changed()
                mutable.update {
                    it.copy(
                        base = fresh,
                        draft = merged,
                        uncertain = false,
                        conflict = false,
                        message =
                            when {
                                deleting -> "Запись ещё есть на сервере. Можно повторить удаление после подтверждения"
                                confirmed -> "Сервер подтвердил сохранённые изменения"
                                else -> "Загружена актуальная версия. Ваши изменённые поля сохранены; проверьте и сохраните ещё раз"
                            },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (failure is ApiFailure && failure.status == 404 && failure.code == "library_entry_not_found") {
                    library.changed()
                    mutable.update {
                        it.copy(
                            deleted = true,
                            uncertain = false,
                            conflict = false,
                            message = "Сервер подтвердил отсутствие записи",
                        )
                    }
                } else {
                    mutable.update { it.copy(error = failure.safeMessage()) }
                }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }
}

private fun EntryUpdateRequest.matches(entry: LibraryEntryDto): Boolean =
    (status == null || status == entry.status) &&
        (progress == null || progress == entry.progress) &&
        (if (clearRating) entry.rating == null else rating == null || rating == entry.rating)

val libraryStatuses = listOf("PLANNED", "IN_PROGRESS", "ON_HOLD", "COMPLETED", "DROPPED")
