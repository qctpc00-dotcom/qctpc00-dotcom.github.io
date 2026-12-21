import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.thaicalendar.desk"
    // Compose 1.13 ต้องการ compileSdk 37.1+ → ใช้ 37.2 (API 37 เหมือนเดิม)
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.qctpc00.ourcalendar"
        minSdk = 28
        targetSdk = 37
        // applicationId ของเราเอง — ติดตั้งแยกจากแอปต้นฉบับได้ ไม่ทับกัน
        versionCode = 16
        versionName = "1.7.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // orchestrator: แยก process + ล้างข้อมูลต่อเทสต์ ให้แต่ละเทสต์เริ่มสะอาด
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // ไม่ใส่ abiFilters: androidx.ink มี native lib ต้องมีทั้ง arm64-v8a และ armeabi-v7a
    }

    // รุ่นของแอป (flavor dimension "edition"): public = แจกสาธารณะได้
    // โค้ด/ฟอนต์/ใบอนุญาตเฉพาะรุ่นอยู่ใน src/<รุ่น>/ (ดู edition/EditionThemes.kt)
    flavorDimensions += "edition"
    productFlavors {
        create("public") {
            dimension = "edition"
        }
    }

    // กุญแจเซ็นของเราเอง (คงที่) — build ใหม่จาก GitHub Actions ติดตั้งทับเวอร์ชันเก่าได้ ข้อมูลลายมือไม่หาย
    signingConfigs {
        getByName("debug") {
            storeFile = file("our-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        // Robolectric (ภาพหน้าจอ ScreenshotTest) ต้องใช้ resource/ฟอนต์ของแอป
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":calendar"))
    implementation(project(":holidays"))
    implementation(project(":ink"))
    implementation(project(":inkstore"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.ink.authoring)
    implementation(libs.androidx.ink.brush)
    implementation(libs.androidx.ink.rendering)
    implementation(libs.androidx.ink.strokes)
    implementation(libs.androidx.input.motionprediction)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // ภาพหน้าจอเลย์เอาต์บน JVM (ScreenshotTest)
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// คัดลอก APK เป็นชื่อที่บอกรุ่น: app/build/outputs/dist/ourcalendar-<รุ่น>-<versionName>[-release-unsigned].apk (release ยังไม่มี signingConfig)
// (AGP 9 ไม่มี applicationVariants → ใช้ androidComponents + SingleArtifact.APK)
abstract class CopyNamedApkTask : DefaultTask() {
    @get:InputFiles
    abstract val apkDirectory: DirectoryProperty

    @get:Internal
    abstract val builtArtifactsLoader: Property<com.android.build.api.variant.BuiltArtifactsLoader>

    @get:OutputFile
    abstract val outputApk: RegularFileProperty

    @TaskAction
    fun copyApk() {
        val built = builtArtifactsLoader.get().load(apkDirectory.get())
            ?: throw GradleException("Cannot load APK metadata from ${apkDirectory.get().asFile}")
        val apk = built.elements.singleOrNull()?.outputFile?.let(::File)
            ?: throw GradleException("Expected exactly one APK in ${apkDirectory.get().asFile}, got ${built.elements.size}")
        apk.copyTo(outputApk.get().asFile, overwrite = true)
        logger.lifecycle("APK: ${outputApk.get().asFile}")
    }
}

val appVersionName = android.defaultConfig.versionName ?: "0"

androidComponents {
    onVariants { variant ->
        val flavor = variant.flavorName ?: return@onVariants
        val suffix = if (variant.buildType == "release") "-release-unsigned" else ""
        val variantCap = variant.name.replaceFirstChar { it.uppercase() }
        val copyTask = tasks.register<CopyNamedApkTask>("copy${variantCap}Apk") {
            group = "build"
            description = "Copies the ${variant.name} APK to outputs/dist with an edition-specific file name."
            apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
            builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            outputApk.set(layout.buildDirectory.file("outputs/dist/ourcalendar-$flavor-$appVersionName$suffix.apk"))
        }
        tasks.matching { it.name == "assemble$variantCap" }.configureEach {
            finalizedBy(copyTask)
        }
    }
}

// B-04 (R-005): Block destructive :app instrumented tests unless ANDROID_SERIAL targets an emulator.
// Prevents accidental wipe of real family handwriting on plugged-in tablets (see docs/dev-workflow.md).
val appTestSerialEnv = providers.environmentVariable("ANDROID_SERIAL")
val appTestEmulatorRegex = Regex("^emulator-\\d+$")

fun assertEmulatorSerialForAppTest(taskName: String, serial: String?) {
    if (serial == null || !appTestEmulatorRegex.matches(serial)) {
        throw GradleException(
            "BLOCKED [R-005]: Refusing to run :app:$taskName with ANDROID_SERIAL='${serial ?: "<unset>"}'. " +
                "Only emulator targets (emulator-<port>) are allowed for :app instrumented tests to protect " +
                "real family handwriting data on tablets. Use tools/run-emulator-tests.ps1 or tools/run-emulator-tests.sh."
        )
    }
}

val verifyEmulatorSerialForAppTests = tasks.register("verifyEmulatorSerialForAppTests") {
    group = "verification"
    description = "Verifies ANDROID_SERIAL targets an emulator (emulator-<port>) before running destructive :app tests."
    doLast {
        assertEmulatorSerialForAppTest(name, appTestSerialEnv.orNull)
    }
}

tasks.configureEach {
    if (name.startsWith("connected") && (name.endsWith("AndroidTest") || name == "connectedCheck")) {
        val guardedTaskName = name
        dependsOn(verifyEmulatorSerialForAppTests)
        doFirst {
            assertEmulatorSerialForAppTest(guardedTaskName, appTestSerialEnv.orNull)
        }
    }
}
