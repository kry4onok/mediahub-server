package io.github.kry4onok.mediahub.identity.infrastructure.security

import at.favre.lib.crypto.bcrypt.BCrypt
import io.github.kry4onok.mediahub.identity.port.PasswordHasher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BCryptPasswordHasher(
    private val cost: Int = DEFAULT_COST,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2),
) : PasswordHasher {
    init {
        require(cost in BCrypt.MIN_COST..BCrypt.MAX_COST) {
            "BCrypt cost must be between ${BCrypt.MIN_COST} and ${BCrypt.MAX_COST}"
        }
    }

    override suspend fun hash(password: String): String =
        withContext(dispatcher) {
            withPasswordChars(password) { passwordChars ->
                BCrypt.withDefaults().hashToString(cost, passwordChars)
            }
        }

    override suspend fun matches(
        password: String,
        hash: String,
    ): Boolean =
        withContext(dispatcher) {
            if (password.toByteArray(Charsets.UTF_8).size > 72) return@withContext false
            withPasswordChars(password) { passwordChars ->
                BCrypt.verifyer().verify(passwordChars, hash).verified
            }
        }

    private fun <T> withPasswordChars(
        password: String,
        action: (CharArray) -> T,
    ): T {
        val passwordChars = password.toCharArray()

        return try {
            action(passwordChars)
        } finally {
            passwordChars.fill('\u0000')
        }
    }

    private companion object {
        const val DEFAULT_COST = 12
    }
}
