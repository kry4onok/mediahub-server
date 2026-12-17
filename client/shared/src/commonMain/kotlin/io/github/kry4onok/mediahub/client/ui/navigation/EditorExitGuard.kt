package io.github.kry4onok.mediahub.client.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class EditorExitGuard {
    private val dialog = MutableStateFlow(false)
    val state = dialog.asStateFlow()

    fun request(
        dirty: Boolean,
        pending: Boolean,
        unresolved: Boolean,
    ): Boolean {
        if (pending) return false
        if (dirty || unresolved) {
            dialog.value = true
            return false
        }
        return true
    }

    fun dismiss() {
        dialog.value = false
    }

    fun confirm(): Boolean {
        val open = dialog.value
        dialog.value = false
        return open
    }
}
