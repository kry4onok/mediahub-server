package io.github.kry4onok.mediahub.client.core.network

import io.ktor.client.HttpClient

expect fun platformHttpClient(): HttpClient
