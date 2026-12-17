import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest
import java.time.Duration

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
}
kotlin {
    android {
        namespace = "io.github.kry4onok.mediahub.client.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        androidResources { enable = true }
        withHostTestBuilder {}.configure {}
        withDeviceTestBuilder {}.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        compilerOptions { jvmTarget = JvmTarget.JVM_21 }
    }
    val simulator = iosSimulatorArm64()
    listOf(iosArm64(), simulator).forEach {
        it.binaries.framework {
            baseName = "MediaHubShared"
            isStatic = true
        }
    }
    simulator.testRuns.configureEach {
        executionSource.binary.linkerOpts(
            "-sectcreate",
            "__TEXT",
            "__entitlements",
            project.file("src/iosTest/resources/test-entitlements.plist").absolutePath,
        )
    }
    sourceSets {
        commonMain.dependencies {
            implementation(libs.ktor.core)
            implementation(libs.ktor.json)
            implementation(libs.ktor.serialization)
            implementation(libs.serialization.json)
            implementation(libs.coroutines.core)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.lifecycle.viewmodel)
            implementation(libs.lifecycle.runtime)
            implementation(libs.navigation)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
            implementation(libs.ktor.mock)
        }
        androidMain.dependencies { implementation(libs.ktor.okhttp) }
        iosMain.dependencies { implementation(libs.ktor.darwin) }
        getByName("androidDeviceTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.android.test.core)
            implementation(libs.android.test.runner)
            implementation(libs.android.test.junit)
        }
    }
}

// Keychain needs a booted simulator and a bundle-scoped test identity (KT-61470).
tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    standalone.set(false)
    device.set(providers.environmentVariable("MEDIAHUB_IOS_DEVICE").orElse("booted"))
    timeout.set(Duration.ofMinutes(3))
}
tasks.named("linkDebugTestIosSimulatorArm64") {
    inputs.file("src/iosTest/resources/test-entitlements.plist")
}
