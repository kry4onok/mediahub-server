plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}
kotlin { jvmToolchain(21) }
dependencies {
    api(libs.kafka.clients)
    implementation(libs.coroutines.core)
}
