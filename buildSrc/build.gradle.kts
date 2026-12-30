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

// BannedDependenciesTest reads the project's real list, so a changed list must run the tests again.
tasks.withType<Test>().configureEach {
    inputs
        .file("../config/security/banned-dependencies.txt")
        .withPathSensitivity(PathSensitivity.NONE)
        .withPropertyName("bannedDependencies")
    // LicenseNoticesTest reads the real licence list and its texts.
    inputs
        .dir("../config/licenses")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("licenses")
}
