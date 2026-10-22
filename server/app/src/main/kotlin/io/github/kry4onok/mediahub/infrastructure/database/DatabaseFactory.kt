package io.github.kry4onok.mediahub.infrastructure.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.config.ApplicationConfig

internal object DatabaseFactory {

    fun create(config: ApplicationConfig): HikariDataSource {
        val databaseConfig = config.config("database")

        val hikariConfig = HikariConfig().apply {
            poolName = "mediahub-database-pool"
            jdbcUrl = databaseConfig.property("jdbcUrl").getString()
            username = databaseConfig.property("username").getString()
            password = databaseConfig.property("password").getString()
            driverClassName = "org.postgresql.Driver"
            maximumPoolSize = databaseConfig.property("maximumPoolSize").getString().toInt()
            minimumIdle = databaseConfig.property("minimumIdle").getString().toInt()
            connectionTimeout = databaseConfig.property("connectionTimeoutMs").getString().toLong()
            validationTimeout = databaseConfig.property("validationTimeoutMs").getString().toLong()
        }

        return HikariDataSource(hikariConfig)
    }
}
