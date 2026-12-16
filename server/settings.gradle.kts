pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "mediahub-server"

include(
    ":tests:system",
    ":contracts",
    ":platform:runtime",
    ":platform:messaging",
    ":services:identity",
    ":services:catalog",
    ":services:library",
    ":features:identity",
    ":features:catalog",
    ":features:library",
    ":integrations:anilist",
    ":integrations:tmdb",
)
