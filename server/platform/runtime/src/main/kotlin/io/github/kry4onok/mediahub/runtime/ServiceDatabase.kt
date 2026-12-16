package io.github.kry4onok.mediahub.runtime

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway

class ServiceDatabase private constructor(
    val dataSource: HikariDataSource,
    val entityManagerFactory: EntityManagerFactory,
    maximumPoolSize: Int,
) : AutoCloseable {
    val dispatcher = Dispatchers.IO.limitedParallelism(maximumPoolSize)

    suspend fun ready(): Boolean =
        withContext(dispatcher) {
            dataSource.connection.use { connection ->
                connection.prepareStatement("SELECT 1").use { statement ->
                    statement.queryTimeout = 2
                    statement.executeQuery().use { it.next() }
                }
            }
        }

    override fun close() {
        try {
            entityManagerFactory.close()
        } finally {
            dataSource.close()
        }
    }

    companion object {
        fun open(config: RuntimeConfig): ServiceDatabase {
            val source =
                HikariDataSource(
                    HikariConfig().apply {
                        poolName = "${config.serviceName}-database"
                        jdbcUrl = config.databaseUrl
                        username = config.databaseUser
                        password = config.databasePassword
                        driverClassName = "org.postgresql.Driver"
                        maximumPoolSize = config.databaseMaximumPoolSize
                        minimumIdle = 1
                        connectionTimeout = 5_000
                        validationTimeout = 2_000
                        addDataSourceProperty("connectTimeout", "5")
                        addDataSourceProperty("socketTimeout", "10")
                        addDataSourceProperty("options", "-c statement_timeout=5000 -c lock_timeout=3000")
                    },
                )
            try {
                Flyway
                    .configure()
                    .dataSource(source)
                    .defaultSchema("public")
                    .locations("classpath:db/migration/${config.serviceName}")
                    .load()
                    .migrate()
                val factory = Persistence.createEntityManagerFactory("mediahub", mapOf("jakarta.persistence.nonJtaDataSource" to source))
                return ServiceDatabase(source, factory, config.databaseMaximumPoolSize)
            } catch (cause: Throwable) {
                source.close()
                throw cause
            }
        }
    }
}
