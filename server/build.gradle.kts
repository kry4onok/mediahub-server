plugins {
    base
    alias(libs.plugins.ktlint)
    alias(libs.plugins.protobuf) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.jpa) apply false
    alias(libs.plugins.kotlin.allopen) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktor) apply false
}

group = "io.github.kry4onok.mediahub"
version = "1.0-SNAPSHOT"

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        filter {
            exclude { it.file.path.contains("/build/") }
        }
    }
    plugins.withId("org.jetbrains.kotlin.jvm") {
        tasks.named<Jar>("jar") {
            archiveBaseName.set(project.path.removePrefix(":").replace(":", "-"))
        }
        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            timeout.set(java.time.Duration.ofMinutes(5))
        }
        tasks.named<Test>("test") {
            exclude("**/*IntegrationTest*", "**/*SystemTest*")
            // Some modules contain integration/system tests only; those run in their own tasks.
            failOnNoDiscoveredTests = false
        }
        val testSourceSet = extensions.getByType<SourceSetContainer>()["test"]
        val integrationTest by tasks.registering(Test::class) {
            description = "Runs integration tests against real PostgreSQL/Kafka. Requires Docker."
            group = "verification"
            testClassesDirs = testSourceSet.output.classesDirs
            classpath = testSourceSet.runtimeClasspath
            include("**/*IntegrationTest*")
            shouldRunAfter(tasks.named("test"))
        }
    }
}
