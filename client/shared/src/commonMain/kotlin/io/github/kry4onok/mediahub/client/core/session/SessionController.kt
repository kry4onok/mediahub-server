package io.github.kry4onok.mediahub.client.core.session

import io.github.kry4onok.mediahub.client.core.network.ApiClient
import io.github.kry4onok.mediahub.client.core.network.ApiFailure
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.network.UserDto
import io.github.kry4onok.mediahub.client.feature.auth.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

typealias ApiFactory = (ServerAddress, String?) -> ApiClient

data class SessionState(
    val address: ServerAddress,
    val generation: Long = 0,
    val user: UserDto? = null,
    val restoring: Boolean = false,
    val changingServer: Boolean = false,
    val canRestore: Boolean = false,
    val cleanupRequired: Boolean = false,
    val error: String? = null,
)

/** Never placed in UI state, saved state or logs. Each request captures one origin/token pair. */
class SessionLease internal constructor(
    val address: ServerAddress,
    val generation: Long,
    internal val token: String?,
)

class SessionController(
    address: ServerAddress,
    private val store: SessionStore,
    private val apiFactory: ApiFactory,
    private val saveAddress: suspend (ServerAddress) -> Unit,
) {
    constructor(address: ServerAddress, store: SessionStore, apiFactory: ApiFactory) : this(address, store, apiFactory, {})

    private val mutable = MutableStateFlow(SessionState(address))
    val state = mutable.asStateFlow()
    private val storage = Mutex()
    private var token: String? = null

    fun lease(): SessionLease = SessionLease(state.value.address, state.value.generation, token)

    fun isCurrent(lease: SessionLease): Boolean = state.value.generation == lease.generation && state.value.address == lease.address

    private fun ensureCurrent(lease: SessionLease) {
        if (!isCurrent(lease)) throw CancellationException("Session changed")
    }

    fun publishUser(
        lease: SessionLease,
        user: UserDto,
    ) {
        ensureCurrent(lease)
        mutable.update { it.copy(user = user, error = null) }
    }

    fun authRepository(): AuthRepository {
        val lease = lease()
        return object : AuthRepository {
            override suspend fun register(
                email: String,
                password: String,
                name: String,
            ) {
                ensureCurrent(lease)
                apiFactory(lease.address, null).use { it.register(email.trim().lowercase(), password, name.trim()) }
                ensureCurrent(lease)
            }

            override suspend fun login(
                email: String,
                password: String,
            ) {
                ensureCurrent(lease)
                check(!state.value.cleanupRequired) { "Session cleanup required" }
                val auth = apiFactory(lease.address, null).use { it.login(email.trim().lowercase(), password) }
                storage.withLock {
                    ensureCurrent(lease)
                    store.write(lease.address.origin, auth.accessToken)
                    ensureCurrent(lease)
                    token = auth.accessToken
                    mutable.update { it.copy(generation = it.generation + 1, user = auth.user, canRestore = false, error = null) }
                }
            }
        }
    }

    suspend fun restore() {
        if (state.value.restoring || state.value.cleanupRequired) return
        val lease = lease()
        mutable.update { it.copy(restoring = true, error = null) }
        try {
            val saved =
                storage.withLock {
                    ensureCurrent(lease)
                    store.read(lease.address.origin)
                }
            ensureCurrent(lease)
            if (saved == null) {
                mutable.update { it.copy(restoring = false, canRestore = false) }
                return
            }
            token = saved
            val user = request(SessionLease(lease.address, lease.generation, saved)) { profile() }
            ensureCurrent(lease)
            mutable.update { it.copy(user = user, restoring = false, canRestore = false) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (isCurrent(lease)) mutable.update { it.copy(error = failure.safeMessage(), canRestore = token != null) }
        } finally {
            if (isCurrent(lease)) mutable.update { it.copy(restoring = false) }
        }
    }

    suspend fun <T> request(
        lease: SessionLease,
        block: suspend ApiClient.() -> T,
    ): T {
        ensureCurrent(lease)
        try {
            val result = apiFactory(lease.address, lease.token).use { it.block() }
            ensureCurrent(lease)
            return result
        } catch (failure: ApiFailure) {
            if (failure.status == 401 && isCurrent(lease)) signOut("Войдите снова: сессия завершилась")
            throw failure
        }
    }

    suspend fun signOut(message: String? = null): Unit =
        withContext(NonCancellable) {
            val old = state.value.address
            token = null
            mutable.value = SessionState(old, state.value.generation + 1, cleanupRequired = true, error = message)
            val generation = state.value.generation
            try {
                storage.withLock { store.clear(old.origin) }
                if (state.value.generation == generation) mutable.update { it.copy(cleanupRequired = false) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (state.value.generation == generation) mutable.update { it.copy(error = "Не удалось удалить сессию. Повторите выход") }
            }
        }

    suspend fun changeServer(address: ServerAddress): Unit =
        withContext(NonCancellable) {
            if (address == state.value.address) return@withContext
            signOut()
            if (state.value.cleanupRequired) return@withContext
            mutable.update { it.copy(changingServer = true, cleanupRequired = true) }
            try {
                storage.withLock { store.clear(address.origin) }
                saveAddress(address)
                token = null
                mutable.value = SessionState(address, state.value.generation + 1)
            } catch (failure: Exception) {
                mutable.update {
                    it.copy(
                        changingServer = false,
                        cleanupRequired = false,
                        error = "Не удалось сохранить адрес сервера. Откройте настройки и попробуйте ещё раз",
                    )
                }
                throw failure
            }
        }
}

fun Exception.safeMessage(): String =
    (this as? ApiFailure)?.userMessage ?: "Не удалось выполнить действие на устройстве. Попробуйте ещё раз"
