plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

android {
    namespace = "io.github.andrealfabet.stored"
    compileSdk {
        // Compose 1.13 (BOM 2026.12.00) needs Android 17 minor API level 37.1 or later.
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.andrealfabet.stored"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // New library versions are chosen deliberately (see design.md section 11), not by lint.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

ktlint {
    version.set(libs.versions.ktlint.get())
    android.set(true)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom("src/main/java", "src/test/java", "src/androidTest/java")
}

// Bans that detekt cannot express without type resolution.
val checkForbiddenPatterns by tasks.registering {
    group = "verification"
    description = "Fails on destructive Room migrations anywhere in app sources."
    val sources = fileTree("src") { include("**/*.kt") }
    val appDir = projectDir
    inputs.files(sources)
    doLast {
        val banned = listOf("fallbackToDestructiveMigration")
        val hits =
            sources.files.flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    banned.firstOrNull { line.contains(it) }?.let { "${file.relativeTo(appDir)}:${i + 1}: $it is forbidden" }
                }
            }
        if (hits.isNotEmpty()) throw GradleException(hits.joinToString("\n"))
    }
}

tasks.named("check") { dependsOn(checkForbiddenPatterns) }

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}
