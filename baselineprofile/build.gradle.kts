@file:Suppress("UnstableApiUsage")

/*
 * The app's baseline profile generator. Not part of the app: a test APK that drives the app on a
 * device (BaselineProfileGenerator) and records what it runs, which the androidx.baselineprofile
 * plugin then writes to app/src/main/generated/baselineProfiles. With an emulator or a test phone
 * with Android 13 or later on adb (it needs the network, and it walks setup on a fresh install):
 *
 *   ./gradlew :app:generateBaselineProfile
 *
 * builds the app's nonMinifiedRelease and this APK, installs both, runs the generator and writes the
 * rules; commit what changed under app/src/main/generated/baselineProfiles. By hand, with the two
 * APKs installed: am instrument -w -e targetAppId <the app's package>
 *   -e androidx.benchmark.enabledRules BaselineProfile
 *   dev.skye.intertune.baselineprofile/androidx.test.runner.AndroidJUnitRunner
 * and every *-baseline-prof.txt and *-startup-prof.txt it leaves merged as the plugin merges them.
 * A build of the app reads those files and never builds this module.
 */
plugins {
    id("com.android.test")
    kotlin("android")
    id("androidx.baselineprofile")
}

android {
    namespace = "dev.skye.intertune.baselineprofile"
    compileSdk = 36

    defaultConfig {
        // Recording a profile needs Android 9; without root, Android 13.
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The app's own flavours, so each of its variants has a generator to match.
    flavorDimensions += "abi"
    productFlavors {
        create("core") { dimension = "abi" }
        create("full") { dimension = "abi" }
    }

    targetProjectPath = ":app"
    // The test APK runs in its own process and drives the app from outside, as a person would.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}

baselineProfile {
    // The device plugged in or the emulator running, not one Gradle would make.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.uiautomator)
    implementation(libs.benchmark.macro.junit4)
}

// The app's package for the generator (targetAppId), whatever suffix the build gives it.
androidComponents {
    onVariants { variant ->
        val loader = variant.artifacts.getBuiltArtifactsLoader()
        variant.instrumentationRunnerArguments.put(
            "targetAppId",
            variant.testedApks.map { loader.load(it)?.applicationId ?: "" },
        )
    }
}
