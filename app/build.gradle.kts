import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Release signing is read from keystore.properties (git-ignored). Without it, release builds are UNSIGNED.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.patronhubdevs.videosphere"
    compileSdk = (property("vs.compileSdk") as String).toInt()

    defaultConfig {
        applicationId = "com.patronhubdevs.videosphere"
        minSdk = (property("vs.minSdk") as String).toInt()
        targetSdk = (property("vs.targetSdk") as String).toInt()
        versionCode = (property("vs.versionCode") as String).toInt()
        versionName = property("vs.versionName") as String
        buildConfigField("String", "LIBVLC_VERSION", "\"${libs.versions.libvlc.get()}\"")
        buildConfigField("int", "MIN_SDK", property("vs.minSdk") as String)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    // LibVLC ships a native lib per ABI; per-ABI APK splits keep APKs small. The AAB splits by ABI on its own.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        // LibVLC native libraries must remain extractable/unstripped to be replaceable (LGPL relinking).
        jniLibs.useLegacyPackaging = true
    }

    lint { abortOnError = true; checkReleaseBuilds = true }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":media-engine"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // media-engine depends on libvlc-all with `implementation`; the app needs the Media classes only via the engine.
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.uiautomator)
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// PatronHubDevs APK Integrity: manifest + report for the FINAL SIGNED release APKs (see INTEGRITY.md).
// Not wired into assembleRelease on purpose: it needs Python 3 and the Android SDK build-tools, and an unsigned build must not fail.
// Run:  .\gradlew.bat generateReleaseManifest   (requires keystore.properties so the APKs are signed; refuses unsigned APKs)
tasks.register<Exec>("generateReleaseManifest") {
    group = "release"
    description = "Generates release-manifest.json (schema v1) and a report for the signed release APKs into <root>/release."
    dependsOn("assembleRelease")
    val windows = System.getProperty("os.name").lowercase().contains("windows")
    commandLine(
        if (windows) "py" else "python3",
        rootProject.file("tools/release_manifest.py").absolutePath,
        "--apk-dir", layout.buildDirectory.dir("outputs/apk/release").get().asFile.absolutePath,
        "--out", rootProject.file("release").absolutePath,
        "--channel", (findProperty("vs.releaseChannel") as String?) ?: "stable",
    )
}
