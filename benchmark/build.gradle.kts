import java.time.LocalDate

// Macrobenchmark and Baseline Profile generator for :app (spec 5, ADR-33). Test-only module: nothing here ships.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

android {
    namespace = "io.github.andrealfabet.stored.benchmark"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 29
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"
    // The test APK drives the app from its own process.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    lint {
        warningsAsErrors = true
        abortOnError = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

// Profiles and measurements come from a connected device, not a Gradle managed emulator (ADR-34). That device is
// the Pixel_10 AVD, since the reference phone's vendor freezer hangs the benchmark process (ADR-48).
baselineProfile {
    useConnectedDevices = true
}

ktlint {
    version.set(libs.versions.ktlint.get())
    android.set(true)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom("src/main/java")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.junit)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

// Median, p90 and range of the last run as docs/perf/<date>-macrobenchmark.md (REQ-33.6, ADR-37). A run on another
// device replaces the output folder, so results of several devices are copied to one folder first and passed with
// -PbenchmarkResults=<folder>.
tasks.register<SummarizeBenchmarksTask>("summarizeBenchmarks") {
    group = "verification"
    description = "Writes the benchmark results of the last run to docs/perf."
    val folder =
        providers.gradleProperty("benchmarkResults").map { file(it) }.orElse(
            layout.buildDirectory
                .dir("outputs/connected_android_test_additional_output/benchmarkRelease")
                .map { it.asFile },
        )
    results.from(fileTree(folder) { include("**/*-benchmarkData.json") })
    date.set(providers.gradleProperty("benchmarkDate").orElse(providers.provider { LocalDate.now().toString() }))
    commit.set(
        providers
            .exec { commandLine("git", "rev-parse", "--short", "HEAD") }
            .standardOutput.asText
            .map { it.trim() },
    )
    notes.set(rootProject.layout.projectDirectory.dir("docs/perf"))
}
