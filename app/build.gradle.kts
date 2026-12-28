import java.util.zip.ZipFile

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

// Bans that detekt cannot express without type resolution.
val checkForbiddenPatterns =
    tasks.register("checkForbiddenPatterns") {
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
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.room.testing)
}

/** REQ-8.4: the release APK must not call android.util.Log (checked with the SDK's dexdump). */
abstract class VerifyNoLogCallsTask : DefaultTask() {
    @get:InputDirectory
    abstract val apkDir: DirectoryProperty

    @get:InputFile
    abstract val dexdump: RegularFileProperty

    @get:Internal
    abstract val workDir: DirectoryProperty

    @TaskAction
    fun verify() {
        val apk =
            apkDir
                .get()
                .asFile
                .walk()
                .first { it.extension == "apk" }
        val out =
            workDir.get().asFile.apply {
                deleteRecursively()
                mkdirs()
            }
        val logCall = Regex("""invoke-static.*Landroid/util/Log;\.(v|d|i|w|e|wtf|println):""")
        val hits = mutableListOf<String>()
        ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { it.name.matches(Regex("classes\\d*\\.dex")) }.forEach { entry ->
                val dex = File(out, entry.name)
                zip.getInputStream(entry).use { input -> dex.outputStream().use { input.copyTo(it) } }
                val proc = ProcessBuilder(dexdump.get().asFile.absolutePath, "-d", dex.absolutePath).redirectErrorStream(true).start()
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.filter { logCall.containsMatchIn(it) }.forEach { hits += it.trim() }
                }
                proc.waitFor()
            }
        }
        if (hits.isNotEmpty()) {
            throw GradleException(
                "Release APK still calls android.util.Log ${hits.size} times, e.g.:\n" + hits.take(5).joinToString("\n"),
            )
        }
        logger.lifecycle("No android.util.Log calls in ${apk.name}")
    }
}

tasks.register<VerifyNoLogCallsTask>("verifyReleaseNoLog") {
    group = "verification"
    val exe = if (System.getProperty("os.name").startsWith("Windows")) "dexdump.exe" else "dexdump"
    apkDir.set(layout.buildDirectory.dir("outputs/apk/release"))
    dexdump.set(androidComponents.sdkComponents.sdkDirectory.map { it.file("build-tools/${android.buildToolsVersion}/$exe") })
    workDir.set(layout.buildDirectory.dir("tmp/verifyReleaseNoLog"))
    dependsOn("assembleRelease")
}
