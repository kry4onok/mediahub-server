package io.github.kry4onok.mediahub.client.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

actual fun platformHttpClient(): HttpClient =
    HttpClient(Darwin) {
        engine {
            configureSession {
                timeoutIntervalForRequest = 12.0
                timeoutIntervalForResource = 12.0
                HTTPMaximumConnectionsPerHost = 4
            }
        }
    }
