package io.github.kry4onok.mediahub.client.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.session.ApiFactory
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.safeMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ServerConnectionState(
    val address: String,
    val addressError: String? = null,
    val pending: Boolean = false,
    val confirmChange: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class ServerConnectionViewModel(
    private val session: SessionController,
    private val apiFactory: ApiFactory,
    private val allowHttp: Boolean,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope
    private val mutable = MutableStateFlow(ServerConnectionState(session.state.value.address.origin))
    val state = mutable.asStateFlow()
    private var candidate: ServerAddress? = null

    fun address(value: String) {
        if (!state.value.pending) {
            mutable.update {
                it.copy(address = value, addressError = null, error = null, message = null, confirmChange = false)
            }
        }
    }

    private fun validated(): ServerAddress? =
        try {
            ServerAddress.parse(state.value.address).also {
                require(allowHttp || it.origin.startsWith("https://")) { "В этой сборке нужен адрес https://" }
            }
        } catch (failure: IllegalArgumentException) {
            mutable.update { it.copy(addressError = failure.message) }
            null
        }

    fun check() {
        if (state.value.pending) return
        val address = validated() ?: return
        mutable.update { it.copy(pending = true, error = null, message = null) }
        work.launch {
            try {
                apiFactory(address, null).use { it.searchMedia("", null, 1, 0) }
                mutable.update { it.copy(message = "Соединение установлено. Каталог доступен") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.update { it.copy(error = failure.safeMessage()) }
            } finally {
                mutable.update { it.copy(pending = false) }
            }
        }
    }

    fun save() {
        if (state.value.pending) return
        val address = validated() ?: return
        if (address == session.state.value.address) {
            mutable.update { it.copy(message = "Этот адрес уже используется") }
            return
        }
        candidate = address
        mutable.update { it.copy(confirmChange = true) }
    }

    fun cancelChange() {
        candidate = null
        mutable.update { it.copy(confirmChange = false) }
    }

    fun confirmChange() {
        if (state.value.pending || !state.value.confirmChange) return
        val address = candidate ?: return
        mutable.update { it.copy(confirmChange = false, pending = true) }
        work.launch {
            try {
                session.changeServer(address)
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
