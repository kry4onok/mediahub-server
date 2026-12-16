plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
kotlin { jvmToolchain(21) }
dependencies {
    api(project(":contracts"))
    api(libs.ktor.server.core)
    api(libs.ktor.server.netty)
    api(libs.ktor.server.content.negotiation)
    api(libs.ktor.serialization.kotlinx.json)
    api(libs.ktor.server.call.logging)
    api(libs.ktor.server.status.pages)
    api(libs.ktor.server.auth)
    api(libs.ktor.server.auth.jwt)
    api(libs.ktor.server.swagger)
    api(libs.hikari.cp)
    api(libs.hibernate.core)
    api(libs.jakarta.persistence.api)
    api(libs.java.jwt)
    api(libs.flyway.core)
    api(libs.flyway.postgresql)
    api(libs.grpc.netty)
    api(libs.coroutines.core)
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.logback.classic)
    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.coroutines.test)
}
