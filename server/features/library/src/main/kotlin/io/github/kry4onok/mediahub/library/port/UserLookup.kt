package io.github.kry4onok.mediahub.library.port

import java.util.UUID

fun interface UserLookup {
    suspend fun exists(userId: UUID): Boolean
}
