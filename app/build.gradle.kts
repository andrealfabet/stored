plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.baselineprofile)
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
        // REQ-36.2: from the release tag or branch in CI, otherwise a development version.
        val version = VersionScheme.of(providers.gradleProperty("stored.version").orNull)
        versionCode = version.code
        versionName = version.name
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // REQ-36.1: the release key is never in the repository. Without it the release APK is unsigned.
    val signing =
        ReleaseSigning.read(rootDir, { logger.warn("w: $it") }) { name ->
            providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull
        }
    if (signing != null) {
        signingConfigs.create("release") {
            storeFile = signing.storeFile
            storePassword = signing.storePassword
            keyAlias = signing.keyAlias
            keyPassword = signing.keyPassword
            // minSdk 29 reads v2 and v3, so the older JAR signature is not needed.
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // REQ-36.3: no commit info in the APK; the release tag already says which commit it is.
            vcsInfo.include = false
        }
    }

    // REQ-36.3: the encrypted dependency list is only of use to Google Play, and Stored is not published there.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Fakes and interface contracts shared by JVM and instrumented tests.
    sourceSets {
        getByName("test").kotlin.srcDir("src/sharedTest/java")
        getByName("androidTest").kotlin.srcDir("src/sharedTest/java")
        // Exported Room schemas, read by MigrationTestHelper.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // New library versions are chosen deliberately (see design.md section 11), not by lint.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

ksp {
    // REQ-5.8: exported schemas are committed; every change needs an explicit migration.
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

ktlint {
    version.set(libs.versions.ktlint.get())
    android.set(true)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom("src/main/java", "src/test/java", "src/sharedTest/java", "src/androidTest/java")
}

val checkForbiddenPatterns =
    tasks.register("checkForbiddenPatterns") {
        group = "verification"
        description = "Fails on destructive Room migrations and toasts in app sources, and on R8 full mode turned off."
        val sources = fileTree("src") { include("**/*.kt") }
        val gradleProperties = rootProject.file("gradle.properties")
        val appDir = projectDir
        inputs.files(sources, gradleProperties)
        doLast {
            val hits =
                sources.files.flatMap { ForbiddenPatterns.inSource(it.relativeTo(appDir).path, it.readLines()) } +
                    ForbiddenPatterns.inGradleProperties(gradleProperties.name, gradleProperties.readLines())
            if (hits.isNotEmpty()) throw GradleException(hits.joinToString("\n"))
        }
    }

tasks.named("check") { dependsOn(checkForbiddenPatterns) }

// REQ-33.8, spec 5 ADR-35: the sample vault the benchmarks import, written by production code on the test classpath.
val benchmarkFixture = rootProject.file("benchmark/src/main/assets/bench-vault.stored")

tasks.register<JavaExec>("writeBenchmarkFixture") {
    group = "benchmark"
    description = "Writes the fake vault that :benchmark imports. Run after changing BenchmarkVault, then commit the file."
    val unitTest = tasks.named<Test>("testDebugUnitTest").get()
    classpath = unitTest.classpath
    javaLauncher.set(unitTest.javaLauncher)
    mainClass.set("io.github.andrealfabet.stored.data.backup.BenchmarkVaultKt")
    args(benchmarkFixture.path)
}

// BenchmarkFixtureTest reads the committed file, so a changed file must run the tests again.
tasks.withType<Test>().configureEach {
    inputs.files(benchmarkFixture).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("benchmarkFixture")
}

/**
 * REQ-8.1 to REQ-8.3: the merged manifest (including every dependency) must not request INTERNET,
 * must disable Android backup, and may export only the launcher activity.
 */
abstract class VerifyMergedManifestTask : DefaultTask() {
    @get:InputFile
    abstract val mergedManifest: RegularFileProperty

    /** Exported components accepted in this variant (e.g. the debug-only Compose preview activity). */
    @get:Input
    abstract val allowedExported: ListProperty<String>

    @TaskAction
    fun verify() {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val factory =
            javax.xml.parsers.DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(mergedManifest.get().asFile)
        val problems = mutableListOf<String>()

        val permissions = doc.getElementsByTagName("uses-permission")
        for (i in 0 until permissions.length) {
            val name = (permissions.item(i) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
            if (name == "android.permission.INTERNET") problems += "INTERNET permission is declared"
        }

        val app = doc.getElementsByTagName("application").item(0) as org.w3c.dom.Element
        if (app.getAttributeNS(androidNs, "allowBackup") != "false") problems += "android:allowBackup must be false"
        if (app.getAttributeNS(androidNs, "dataExtractionRules").isEmpty()) problems += "android:dataExtractionRules missing"
        if (app.getAttributeNS(androidNs, "fullBackupContent").isEmpty()) problems += "android:fullBackupContent missing"

        for (tag in listOf("activity", "activity-alias", "service", "receiver", "provider")) {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as org.w3c.dom.Element
                if (el.getAttributeNS(androidNs, "exported") != "true") continue
                val componentName = el.getAttributeNS(androidNs, "name")
                // Only the system and the shell hold DUMP, so components guarded by it are not reachable by apps.
                if (el.getAttributeNS(androidNs, "permission") == "android.permission.DUMP") continue
                if (componentName in allowedExported.get()) continue
                val isLauncher =
                    tag == "activity" &&
                        el.getElementsByTagName("category").let { cats ->
                            (0 until cats.length).any {
                                (cats.item(it) as org.w3c.dom.Element).getAttributeNS(androidNs, "name") ==
                                    "android.intent.category.LAUNCHER"
                            }
                        }
                if (!isLauncher) problems += "$tag $componentName is exported"
            }
        }

        if (problems.isNotEmpty()) throw GradleException("Merged manifest check failed:\n- " + problems.joinToString("\n- "))
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val verify =
            tasks.register<VerifyMergedManifestTask>("verify${name}MergedManifest") {
                group = "verification"
                mergedManifest.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST))
                allowedExported.set(
                    if (variant.buildType == "debug") listOf("androidx.compose.ui.tooling.PreviewActivity") else emptyList(),
                )
            }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(verify) }
    }

    // REQ-34.4: SecureWindowCoverageTest reads which functions open a window from here (spec 5 ADR-40).
    onVariants(selector().withName("debug")) { variant ->
        val generateSecureWindowInventory =
            tasks.register<GenerateSecureWindowInventoryTask>("generateSecureWindowInventory") {
                group = "verification"
                description = "Lists the functions that open a secure window, for SecureWindowCoverageTest."
                sources.from(fileTree("src/main/java") { include("**/*.kt") })
            }
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(
            generateSecureWindowInventory,
            GenerateSecureWindowInventoryTask::outputDir,
        )
        // An alias import or a function reference fails here, before any device is needed.
        tasks.matching { it.name == "check" }.configureEach { dependsOn(generateSecureWindowInventory) }
    }

    // REQ-36.6: the libraries of each variant and their licences, as assets for "Tentang Stored" (ADR-47).
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val generate =
            tasks.register<GenerateLicenseNoticesTask>("generate${name}LicenseNotices") {
                rootComponent.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
                licenses.set(rootProject.layout.projectDirectory.dir("config/licenses"))
            }
        variant.sources.assets?.addGeneratedSourceDirectory(generate) { it.outputDir }
    }

    // REQ-34.3: what the release APK really contains, transitive libraries included (spec 5 ADR-39).
    onVariants(selector().withName("release")) { variant ->
        val checkBannedDependencies =
            tasks.register<CheckBannedDependenciesTask>("checkBannedDependencies") {
                group = "verification"
                description = "Fails when a library from config/security/banned-dependencies.txt is on the release classpath."
                rootComponent.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
                bannedList.set(rootProject.file("config/security/banned-dependencies.txt"))
            }
        tasks.matching { it.name == "check" }.configureEach { dependsOn(checkBannedDependencies) }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    ksp(libs.kotlin.metadata.jvm)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.bouncycastle.bcprov)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.room.runtime)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.room.compiler)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":benchmark"))
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.junit4.accessibility)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.room.testing)
}

// REQ-34.2, REQ-32.2, REQ-36.1: the finished APK, not the sources (spec 5 ADR-38).
val verifyReleaseArtifact =
    tasks.register<VerifyReleaseArtifactTask>("verifyReleaseArtifact") {
        group = "verification"
        description = "Checks the release APK: manifest, backup rules, Log calls, Baseline Profile and signature."
        apkDir.set(layout.buildDirectory.dir("outputs/apk/release"))
        releaseCertificate.from(rootProject.file("config/release/release-cert.sha256"))
        requireSignature.set(providers.gradleProperty("stored.requireReleaseSignature").map { it.toBoolean() }.orElse(false))
        buildTools.set(androidComponents.sdkComponents.sdkDirectory.map { it.dir("build-tools/${android.buildToolsVersion}") })
        workDir.set(layout.buildDirectory.dir("tmp/verifyReleaseArtifact"))
        dependsOn("assembleRelease")
    }

tasks.register("generateLicenseNotices") {
    group = "build"
    description = "Writes the third-party licences of the release APK; fails for a library without a known licence."
    dependsOn("generateReleaseLicenseNotices")
}

// The old name of the Log check, which is part of verifyReleaseArtifact now.
tasks.register("verifyReleaseNoLog") {
    group = "verification"
    description = "Same as verifyReleaseArtifact."
    dependsOn(verifyReleaseArtifact)
}
