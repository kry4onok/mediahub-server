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
    ":app",
    ":core",
    ":features:identity",
    ":features:catalog",
    ":features:library",
    ":integrations:anilist",
    ":integrations:tmdb",
    ":integrations:musicbrainz",
)
