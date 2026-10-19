@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.util.Properties

// InterTune's watch app, for Wear OS. Sideloaded only: an app that plays YouTube Music cannot be on
// the Play Store, and F-Droid builds the phone app alone (subdir app, flavour core), so this module
// is configured there but never built. It uses only plugins the phone app already uses, and its
// libraries are fetched only when one of its own tasks runs.
plugins {
    id("com.android.application")
    kotlin("android")
    alias(libs.plugins.compose.compiler)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
}

android {
    // New code, so a namespace of its own rather than the inherited com.dd3boh.outertune.
    namespace = "dev.skye.intertune.wear"
    compileSdk = 36

    defaultConfig {
        // An id of its own, so a phone never offers it as an update of the phone app.
        applicationId = "dev.skye.intertune.wear"
        // Wear OS 3, the first version on Android 11: every watch still updated runs it or later.
        minSdk = 30
        targetSdk = 36
        // A counter of its own. Whether the watch and the phone can talk is the link protocol's
        // version, never these, so either app can be updated alone.
        versionCode = 1
        // The phone release the watch app was made with.
        versionName = "0.13"
    }

    signingConfigs {
        // The phone's release key when keystore.properties is there, as in app/build.gradle.kts, and
        // no signing config otherwise, which is how AGP is asked for an unsigned release.
        if (!keystoreProperties.isEmpty) {
            create("ot_release") {
                storeFile = file(keystoreProperties["storeFile"] as String)
                (keystoreProperties["keyAlias"] as? String)?.let { keyAlias = it }
                (keystoreProperties["keyPassword"] as? String)?.let { keyPassword = it }
                (keystoreProperties["storePassword"] as? String)?.let { storePassword = it }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("ot_release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
        // What goes on a watch to be tried: shrunk and optimised like the release, since a debug
        // build stutters on a watch (41% of frames late on a Pixel Watch 4 against 11% for this, 19
        // Oct 2026), but signed with the debug key and under its own id, name and taped icon, so it
        // sits beside a release and is never taken for one.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // As the phone app's reproducible build has it: no dependency list signed into the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        // Hands the unit tests the merged manifest, so ManifestTest sees what every library added too.
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(project(":wearlink"))

    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.activity)
    // Only for AmbientLifecycleObserver, which says when the watch dims: an app that targets SDK 36
    // stays on the dim screen on Wear OS 6 and later, so it must know when to draw its dim form.
    implementation(libs.wear.ambient)

    // The previews' annotations, and, in debug builds only, what draws them.
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}

// Every Java compile on the same JDK 21 as the Kotlin, as in the phone app.
tasks.withType<JavaCompile>().configureEach {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(21)) })
}
