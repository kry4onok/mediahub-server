plugins {
    application
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
kotlin { jvmToolchain(21) }
application { mainClass.set("io.github.kry4onok.mediahub.catalog.service.MainKt") }
dependencies {
    implementation(project(":integrations:anilist"))
    implementation(project(":integrations:tmdb"))
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(project(":platform:messaging"))
    implementation(project(":features:catalog"))
    implementation(project(":platform:runtime"))
    testImplementation(kotlin("test"))
    testImplementation(libs.grpc.inprocess)
    testImplementation(libs.postgresql)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.kafka)
    testImplementation(libs.testcontainers.junit.jupiter)
}
