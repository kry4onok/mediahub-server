package io.github.kry4onok.mediahub.client.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.ApiFailure
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import io.github.kry4onok.mediahub.client.feature.auth.AuthValidation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileState(
    val name: String = "",
    val nameError: String? = null,
    val pending: Boolean = false,
    val uncertain: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class ProfileViewModel(
    private val session: SessionController,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val lease = session.lease()
    private val mutable =
        MutableStateFlow(
            ProfileState(
                name =
                    session.state.value.user
                        ?.displayName
                        .orEmpty(),
            ),
        )
    val state = mutable.asStateFlow()
    private var sentName: String? = null

    fun name(value: String) {
        if (!state.value.pending) mutable.update { it.copy(name = value, nameError = null, message = null) }
    }

    fun save(): Job? {
        if (state.value.pending || state.value.uncertain) return null
        val name = state.value.name.trim()
        val error = AuthValidation.name(name)
        mutable.update { it.copy(nameError = error, message = null) }
        if (error != null) return null
        sentName = name
        mutable.update { it.copy(pending = true, error = null) }
        return work.launch {
            try {
                val user = session.request(lease) { updateProfile(name) }
                session.publishUser(lease, user)
                mutable.update { it.copy(name = user.displayName, message = "Имя сохранено") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.safeMessage(), uncertain = (failure as? ApiFailure)?.resultMayBeUnknown == true) }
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
                val user = session.request(lease) { profile() }
                session.publishUser(lease, user)
                mutable.update {
                    it.copy(
                        uncertain = false,
                        message =
                            if (user.displayName ==
                                sentName
                            ) {
                                "Сервер подтвердил сохранённое имя"
                            } else {
                                "На сервере: ${user.displayName}. Ваш ввод сохранён; можно отправить его ещё раз"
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
