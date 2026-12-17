package io.github.kry4onok.mediahub.client

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import io.github.kry4onok.mediahub.client.core.network.ServerAddress
import io.github.kry4onok.mediahub.client.core.session.IosSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

fun createMainViewController(debug: Boolean): UIViewController =
    ComposeUIViewController {
        val container =
            remember {
                val preferences = NSUserDefaults.standardUserDefaults
                val fallback = if (debug) "http://localhost:8080" else "https://localhost:8443"
                val initial =
                    runCatching { preferences.stringForKey("mediahub.serverOrigin")?.let(ServerAddress::parse)?.origin }
                        .getOrNull()
                        ?.takeIf { debug || it.startsWith("https://") } ?: fallback
                ApplicationContainer(IosSessionStore(), initial, debug) { origin ->
                    withContext(Dispatchers.IO) { preferences.setObject(origin, forKey = "mediahub.serverOrigin") }
                }
            }
        DisposableEffect(container) { onDispose { container.close() } }
        App(container)
    }
