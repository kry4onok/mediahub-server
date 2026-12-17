package io.github.kry4onok.mediahub.client

import io.github.kry4onok.mediahub.client.core.network.ApiClient
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.network.platformHttpClient
import io.github.kry4onok.mediahub.client.core.session.ApiFactory
import io.github.kry4onok.mediahub.client.core.session.SessionController
import io.github.kry4onok.mediahub.client.core.session.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Platform supplies secure storage and ordinary connection preferences; UI and behavior are shared. */
class ApplicationContainer(
    store: SessionStore,
    initialAddress: String,
    val allowHttp: Boolean,
    saveAddress: suspend (String) -> Unit,
) : AutoCloseable {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val apiFactory: ApiFactory = { address, token -> ApiClient(address, platformHttpClient()) { token } }
    val session = SessionController(ServerAddress.parse(initialAddress), store, apiFactory) { saveAddress(it.origin) }

    override fun close() {
        scope.cancel()
    }
}
