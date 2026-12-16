package io.github.kry4onok.mediahub.runtime

class RuntimeConfig private constructor(
    val serviceName: String,
    val httpPort: Int,
    val grpcPort: Int,
    val databaseUrl: String,
    val databaseUser: String,
    val databasePassword: String,
    val databaseMaximumPoolSize: Int,
    val jwtSecret: String,
    val jwtIssuer: String,
    val jwtAudience: String,
    val jwtTtlSeconds: Long,
    val serviceToken: String,
    val kafkaBootstrapServers: String,
    val rpcDeadlineMillis: Long,
    val rpcMaxAttempts: Int,
    val identityTarget: String,
    val catalogTarget: String,
    val kafkaConsumerGroup: String,
) {
    companion object {
        fun load(
            service: String,
            environment: Map<String, String> = System.getenv(),
        ): RuntimeConfig {
            require(service in setOf("identity", "catalog", "library")) { "Unknown service" }

            fun required(key: String) =
                environment[key]?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("$key must be configured")

            fun number(
                key: String,
                default: Long,
                range: LongRange,
            ): Long {
                val value = environment[key]?.let { it.toLongOrNull() ?: error("$key must be numeric") } ?: default
                require(value in range) { "$key must be in $range" }
                return value
            }
            val secret = required("JWT_SECRET")
            val token = required("SERVICE_TOKEN")
            require(secret.toByteArray().size >= 32) { "JWT_SECRET must contain at least 32 bytes" }
            require(token.toByteArray().size >= 32) { "SERVICE_TOKEN must contain at least 32 bytes" }
            return RuntimeConfig(
                service,
                number("PORT", 8080, 1..65535L).toInt(),
                number("GRPC_PORT", 50051, 1..65535L).toInt(),
                environment["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/$service",
                environment["DATABASE_USER"] ?: service,
                required("DATABASE_PASSWORD"),
                number("DATABASE_MAXIMUM_POOL_SIZE", 10, 1..64L).toInt(),
                secret,
                environment["JWT_ISSUER"] ?: "mediahub",
                environment["JWT_AUDIENCE"] ?: "mediahub-users",
                number("JWT_ACCESS_TOKEN_TTL_SECONDS", 3600, 1..86400L),
                token,
                environment["KAFKA_BOOTSTRAP_SERVERS"] ?: "localhost:9092",
                number("RPC_DEADLINE_MS", 2000, 1..30000L),
                number("RPC_MAX_ATTEMPTS", 3, 1..5L).toInt(),
                environment["IDENTITY_GRPC_TARGET"] ?: "localhost:50051",
                environment["CATALOG_GRPC_TARGET"] ?: "localhost:50052",
                environment["KAFKA_CONSUMER_GROUP"] ?: "catalog-ratings-v1",
            )
        }
    }
}
