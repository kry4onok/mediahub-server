package io.github.kry4onok.mediahub.infrastructure.database

import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import javax.sql.DataSource

internal object JpaFactory {

    fun create(dataSource: DataSource): EntityManagerFactory =
        Persistence.createEntityManagerFactory(
            PERSISTENCE_UNIT_NAME,
            mapOf(
                "jakarta.persistence.nonJtaDataSource" to dataSource,
            ),
        )

    private const val PERSISTENCE_UNIT_NAME = "mediahub"
}
