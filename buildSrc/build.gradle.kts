// Logic of the project's own Gradle tasks, as plain Kotlin with unit tests (spec 5, tasks.md "Aturan").
plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    testImplementation(libs.junit)
}
