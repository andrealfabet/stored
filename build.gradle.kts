buildscript {
    dependencies {
        constraints {
            // The Android Gradle Plugin asks for 2.0.6, which has CVE-2021-33813.
            classpath("org.jdom:jdom2:2.0.6.1")
            // The Android Gradle Plugin asks for 1.80.2: CVE-2026-8763, CVE-2026-13506, CVE-2026-12860.
            classpath("org.bouncycastle:bcprov-jdk18on:1.87")
            classpath("org.bouncycastle:bcpkix-jdk18on:1.87")
            classpath("org.bouncycastle:bcutil-jdk18on:1.87")
            // The Android Gradle Plugin asks for 0.9.5: CVE-2024-29371.
            classpath("org.bitbucket.b_c:jose4j:0.9.7")
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.baselineprofile) apply false
    // Pins the Kotlin Gradle Plugin version used by AGP's built-in Kotlin support.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.dependency.check)
}

// Known vulnerabilities in the app's libraries and in the Gradle plugins (REQ-34.8, ADR-42): dependencyCheckAggregate.
dependencyCheck {
    scanBuildEnv = true
    failBuildOnCVSS = 0f
    // An entry whose finding is gone has to be removed.
    failBuildOnUnusedSuppressionRule = true
    suppressionFile = file("config/security/dependency-check-suppressions.xml").path
    formats = listOf("HTML", "JSON")
    nvd { providers.environmentVariable("NVD_API_KEY").orNull?.let { apiKey = it } }
    analyzers {
        // Needs an account of its own; Dependency Review covers the GitHub advisories.
        ossIndex { enabled = false }
        // Stored has no npm packages; these would run Yarn on files inside the Kotlin plugin.
        nodePackage { enabled = false }
        nodeAudit {
            enabled = false
            yarnEnabled = false
            pnpmEnabled = false
        }
    }
}

// Fixed versions of build tools' own libraries, where the tool still asks for a vulnerable one. None is in the APK.
subprojects {
    configurations.configureEach {
        // Guava CVE-2026-102554 (Hilt, Room, Lint, ktlint, test libraries), Wire CVE-2026-63126 (:benchmark and the
        // build it measures), jsoup CVE-2026-75140 (accessibility tests), OpenTelemetry CVE-2026-45292 and
        // CVE-2026-118259 (ktlint).
        resolutionStrategy.force(
            "com.google.guava:guava:33.8.0-jre",
            "com.squareup.wire:wire-runtime:6.4.5",
            "org.jsoup:jsoup:1.24.1",
            "io.opentelemetry:opentelemetry-api:1.69.1",
        )
        // ktlint asks for org.lz4 1.7.1, which is no longer maintained: CVE-2025-66566, CVE-2026-106451 and others
        // are fixed only in its successor, which has the same packages.
        resolutionStrategy.dependencySubstitution {
            substitute(module("org.lz4:lz4-java")).using(module("at.yawk.lz4:lz4-java:1.17.1"))
        }
        if (name == "androidLintTool") {
            // CVE-2020-13956, CVE-2025-48924; Bouncy Castle as in the buildscript block above
            resolutionStrategy.force(
                "org.apache.httpcomponents:httpclient:4.5.14",
                "org.apache.commons:commons-lang3:3.22.0",
                "org.bouncycastle:bcprov-jdk18on:1.87",
                "org.bouncycastle:bcpkix-jdk18on:1.87",
                "org.bouncycastle:bcutil-jdk18on:1.87",
            )
        }
        if (name.contains("ksp", ignoreCase = true) || name.contains("AnnotationProcessor")) {
            // Room and Hilt check queries with this SQLite at build time.
            resolutionStrategy.force("org.xerial:sqlite-jdbc:3.55.0.0")
        }
    }
}
