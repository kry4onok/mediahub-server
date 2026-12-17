package io.github.kry4onok.mediahub.client.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.ApiFailure
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthRecovery { NONE, LOGIN_CREATED_ACCOUNT, LOGIN_TO_CHECK }

data class AuthState(
    val registering: Boolean = false,
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val emailError: String? = null,
    val passwordError: String? = null,
    val nameError: String? = null,
    val error: String? = null,
    val pending: Boolean = false,
    val recovery: AuthRecovery = AuthRecovery.NONE,
)

class AuthViewModel(
    private val repository: AuthRepository,
    registering: Boolean = false,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(AuthState(registering = registering))
    val state = mutable.asStateFlow()

    fun email(value: String) {
        if (!state.value.pending) mutable.update { it.copy(email = value, emailError = null) }
    }

    fun password(value: String) {
        if (!state.value.pending) mutable.update { it.copy(password = value, passwordError = null) }
    }

    fun name(value: String) {
        if (!state.value.pending) mutable.update { it.copy(name = value, nameError = null) }
    }

    fun mode(registering: Boolean) {
        if (!state.value.pending && state.value.recovery == AuthRecovery.NONE) {
            mutable.update {
                it.copy(registering = registering, error = null, emailError = null, passwordError = null, nameError = null)
            }
        }
    }

    fun submit(): Job? = if (state.value.recovery == AuthRecovery.NONE) send(false) else null

    fun loginExisting(): Job? = send(true)

    private fun send(loginOnly: Boolean): Job? {
        if (state.value.pending) return null
        val form = state.value
        val registering = form.registering && !loginOnly
        val errors =
            form.copy(
                emailError = AuthValidation.email(form.email),
                passwordError = AuthValidation.password(form.password),
                nameError = if (registering) AuthValidation.name(form.name) else null,
                error = null,
            )
        mutable.value = errors
        if (errors.emailError != null || errors.passwordError != null || errors.nameError != null) return null
        mutable.update { it.copy(pending = true) }
        return work.launch {
            var registered = false
            try {
                if (registering) {
                    repository.register(form.email, form.password, form.name)
                    registered = true
                }
                repository.login(form.email, form.password)
                mutable.update { it.copy(password = "") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val recovery =
                    when {
                        registered -> AuthRecovery.LOGIN_CREATED_ACCOUNT
                        registering && (failure as? ApiFailure)?.resultMayBeUnknown == true -> AuthRecovery.LOGIN_TO_CHECK
                        else -> state.value.recovery
                    }
                mutable.update {
                    it.copy(
                        error =
                            when {
                                registered -> "Аккаунт создан. Вход не завершён — попробуйте войти"
                                recovery == AuthRecovery.LOGIN_TO_CHECK -> "Ответ о регистрации потерян. Попробуйте войти с этими данными"
                                (failure as? ApiFailure)?.code == "invalid_credentials" -> "Проверьте email и пароль"
                                else -> failure.safeMessage()
                            },
                        recovery = recovery,
                        emailError =
                            if ((failure as? ApiFailure)?.code ==
                                "email_already_exists"
                            ) {
                                "Этот email уже зарегистрирован — войдите"
                            } else {
                                it.emailError
                            },
                        passwordError =
                            if ((failure as? ApiFailure)?.code ==
                                "invalid_password"
                            ) {
                                "Пароль не соответствует требованиям сервера"
                            } else {
                                it.passwordError
                            },
                        nameError = if ((failure as? ApiFailure)?.code == "invalid_display_name") "Проверьте имя" else it.nameError,
                    )
                }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }
}
