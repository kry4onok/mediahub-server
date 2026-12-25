plugins { alias(libs.plugins.kotlin.jvm) }
kotlin { jvmToolchain(21) }
dependencies {
    testImplementation(kotlin("test"))
    testImplementation(project(":contracts"))
}
val sourceSets = extensions.getByType<SourceSetContainer>()
tasks.register<Test>("systemTest") {
    description = "Runs REST/gRPC/Kafka scenarios against an isolated Compose stack."
    group = "verification"
    doNotTrackState("Exercises a live Compose stack whose state is outside Gradle")
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    include("**/*SystemTest*")
    useJUnitPlatform()
    systemProperty("mediahub.server.dir", rootProject.projectDir.absolutePath)
}
