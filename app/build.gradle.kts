@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.io.FileInputStream
import java.util.Properties
import java.util.zip.ZipFile


plugins {
    id("com.android.application")
    kotlin("android")
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.aboutlibraries)
    // The app's baseline profile: what Android compiles ahead of time. See the baselineProfile block below.
    id("androidx.baselineprofile")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

/**
 * Credentials for the maintainer's services: the Last.fm API account and the polls' gist and Umami
 * site.
 *
 * In services.properties, which is committed. They used to live in the gitignored local.properties,
 * and that made a reproducible F-Droid build impossible: a build from source could never contain
 * what the published APK did. They only work in the app signed with the release key, see
 * BuiltInKeys.kt. local.properties is still read as a fallback, for a checkout whose
 * services.properties has not been filled in. Absent is a supported state: the build works, and
 * the features hide themselves rather than offering what cannot succeed.
 */
val servicesProperties = Properties()
rootProject.file("services.properties").takeIf { it.exists() }?.let { file ->
    FileInputStream(file).use { servicesProperties.load(it) }
}
val localPropertiesFile = rootProject.file("local.properties")
val localProperties = Properties()
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}
fun service(key: String): String =
    servicesProperties.getProperty(key)?.takeIf { it.isNotBlank() } ?: localProperties.getProperty(key, "")

/**
 * The debug app and the Preview: BuildConfig.DEV_BUILD is true in these two and false in every other build (the
 * release, userdebug, the Tester app's beta, the baseline profile's own types). What turns on a feature, a developer
 * row or a test switch reads it. BuildConfig.DEBUG only says whether a build is debuggable: debugging aids alone read
 * it. Decided by the type's name (androidComponents below), so that no initWith carries it to a type made from these.
 */
val devBuildTypes = setOf("debug", "preview")

/**
 * InterTune's application at Discord (discord/DiscordApp), for the debug app and the Preview alone: Discord's developer
 * terms keep it out of open source code, so it comes from the gitignored local.properties (discord.applicationId, as in
 * InterTune for Discord) and never from services.properties. Every other build has none, so that a release built from the
 * public source, as F-Droid does, is still the same file. Absent is fine: a profile then shows no cover.
 */
val discordApplicationId = localProperties.getProperty("discord.applicationId").orEmpty().trim()
    .takeIf { Regex("[0-9]{17,20}").matches(it) }.orEmpty()

android {
    namespace = "com.dd3boh.outertune"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.skye.intertune"
        minSdk = 24
        targetSdk = 36
        versionCode = 107
        versionName = "0.13.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Obfuscated, not encrypted, and the difference matters. Anything the app can read, so
        // can anyone holding the apk. What this does buy is that `strings app.apk | grep` no
        // longer finds the credentials lying in plain sight, which is how they are actually
        // harvested in bulk. Someone reading the code still gets them in a minute.
        //
        // The only real fix is a server relaying the calls, which this app does not have. A leaked
        // Last.fm key costs a rate limit, not an account, and is revocable, so this is the right
        // amount of effort for what is at stake. The values are in the public source now, for
        // reproducible builds, and what keeps them to this app is BuiltInKeys' signature check.
        fun obfuscated(value: String): String {
            // An empty int array, not an empty string. These fields are declared int[], so
            // returning "\"\"" emitted `public static final int[] X = "";` and the whole app
            // stopped compiling the moment local.properties was absent, which is every build
            // from source: a fresh clone, a contributor, and F-Droid's buildserver. Both
            // reveal() functions already turn an empty array back into an empty string, so the
            // features switch themselves off exactly as their comments promise.
            if (value.isEmpty()) return "new int[]{}"
            val mask = "InterTune".toByteArray()
            val out = value.toByteArray().mapIndexed { i, b ->
                (b.toInt() xor mask[i % mask.size].toInt()) and 0xff
            }
            return out.joinToString(prefix = "new int[]{", postfix = "}")
        }
        buildConfigField(
            "int[]",
            "LASTFM_API_KEY",
            obfuscated(service("lastfm.apiKey"))
        )
        buildConfigField(
            "int[]",
            "LASTFM_API_SECRET",
            obfuscated(service("lastfm.apiSecret"))
        )

        // Polls, same treatment and the same honesty about it. None of these is a secret, but the
        // Umami website id lets anyone post events to that site, and the gist url is a maintainer
        // address that does not need to be handed out in a grep.
        buildConfigField(
            "int[]",
            "POLLS_URL",
            obfuscated(service("polls.gistUrl"))
        )
        // The same signed document on the other hosts, asked at once with the gist (SignedDocument.kt),
        // and the one asked only when those give nothing (GitLab).
        buildConfigField(
            "int[]",
            "POLLS_MIRRORS",
            obfuscated(service("polls.mirrors"))
        )
        buildConfigField(
            "int[]",
            "POLLS_LAST_RESORT",
            obfuscated(service("polls.lastResort"))
        )
        buildConfigField(
            "int[]",
            "POLLS_COUNT_URL",
            obfuscated(service("polls.countUrl"))
        )
        buildConfigField(
            "int[]",
            "POLLS_UMAMI_WEBSITE_ID",
            obfuscated(service("polls.umamiWebsiteId"))
        )
    }

    signingConfigs {
        if (!keystoreProperties.isEmpty) {
            create("ot_release") {
                storeFile = file(keystoreProperties["storeFile"] as String)
                (keystoreProperties["keyAlias"] as? String)?.let {
                    keyAlias = it
                }
                (keystoreProperties["keyPassword"] as? String)?.let {
                    keyPassword = it
                }
                (keystoreProperties["storePassword"] as? String)?.let {
                    storePassword = it
                }
            }
        }
        // No else branch. It used to create an empty ot_release here, which the release build
        // type then pointed at, and AGP stops at packaging with "missing required property
        // storeFile" because a signing config with no keystore in it is not a signing config.
        // Leaving the name undefined lets findByName below return null, which is how you ask
        // AGP for an unsigned apk, and unsigned is exactly what a build from source should
        // produce: F-Droid signs its own, and so does anyone else building this without a key.
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("ot_release")
            // The app's own screens in a car (AutoCarService, AutoSettingsService) exist only where
            // Unreleased.AUTO_REWORK is on: a car that finds them draws the app from them, held back or not.
            manifestPlaceholders["carScreens"] = "false"
            // The widget's settings: a dialog. Where Unreleased.WIDGET_ON_WALLPAPER is on (every build with
            // the preview features), a full window over the wallpaper; a dialog there lets the home screen show through.
            manifestPlaceholders["widgetConfigTheme"] = "@style/Theme.InterTune.WidgetConfig"
            // What is held back in Unreleased.kt is off. BuildConfig.PREVIEW_FEATURES, and not BuildConfig.DEBUG, is
            // what a held-back flag reads: DEBUG says the build is debuggable, which the Tester app no longer is.
            buildConfigField("boolean", "PREVIEW_FEATURES", "false")
            // A release build under another name, to time on a test phone beside the apps already there:
            // -PreleaseAppSuffix=.speed installs as dev.skye.intertune.speed. Without the property nothing changes.
            providers.gradleProperty("releaseAppSuffix").orNull?.let { applicationIdSuffix = it }
        }
        debug {
            // A debug build under another name for test runs on a phone whose debug app holds another line (the
            // Pixel 5's, 22 Nov 2026): -PdebugAppSuffix=.walk installs it beside that app. ".debug" otherwise.
            applicationIdSuffix = providers.gradleProperty("debugAppSuffix").orNull ?: ".debug"
            manifestPlaceholders["carScreens"] = "true"
            manifestPlaceholders["widgetConfigTheme"] = "@style/Theme.InterTune.WidgetConfig.Wallpaper"
            // The builds that show what is held back (Unreleased.kt): this one, the preview and the beta type. Each type
            // says it itself, so that none depends on what initWith copies from another.
            buildConfigField("boolean", "PREVIEW_FEATURES", "true")
        }

        // A debug build that installs beside the release and the debug build, for trying a
        // release candidate on a fresh profile without touching the debug install that holds a
        // real library. Its name and shortcuts are in src/preview.
        create("preview") {
            initWith(getByName("debug"))
            // Another name, to time two Previews side by side on a test phone: -PpreviewAppSuffix=.fastpv.
            applicationIdSuffix = providers.gradleProperty("previewAppSuffix").orNull ?: ".preview"
            matchingFallbacks += listOf("debug")
            // Not debuggable since 12 Dec 2026 ("make it FASTER"): Android never compiles a debuggable app ahead of time,
            // and runs one slower besides. What it shows stays: features and developer rows read BuildConfig.DEV_BUILD
            // (devBuildTypes). Still not shrunk, so the traces in his reports stay readable, and signed with this PC's
            // debug key (initWith), so it installs over the debuggable one and keeps its data. Debuggable again, for
            // run-as or a debugger: -PpreviewDebuggable=true. Profilers can still attach (simpleperf, Perfetto).
            isDebuggable = providers.gradleProperty("previewDebuggable").orNull == "true"
            isProfileable = !isDebuggable
            // A preview published for testers carries its own version, so Obtainium can tell one
            // build from the next: tools/preview/publish-preview.sh passes -PpreviewVersion=<stamp>.
            // Without the property nothing changes.
            (project.findProperty("previewVersion") as String?)?.let { versionNameSuffix = "-preview.$it" }
        }

        // userdebug is release builds without minify
        create("userdebug") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
//            isDebuggable = true
            isProfileable = true
            matchingFallbacks += listOf("release")
            buildConfigField("boolean", "PREVIEW_FEATURES", "false")
        }
    }

    // userdebug is release without minify: to a car it says what release says (src/release).
    sourceSets {
        getByName("userdebug") {
            manifest.srcFile("src/release/AndroidManifest.xml")
            res.srcDir("src/release/res")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

// build variants and stuff
//    splits {
//        abi {
//            isEnable = true
//            reset()
//
//            include("x86_64", "x86", "armeabi-v7a", "arm64-v8a")
//            isUniversalApk = true
//        }
//    }

    flavorDimensions.add("abi")

    productFlavors {
        // main version
        create("core") {
            isDefault = true
            dimension = "abi"
        }

        // fully featured version, large file size
        create("full") {
            dimension = "abi"
        }
    }

    applicationVariants.all {
        val variant = this
        variant.outputs
            .map { it as com.android.build.gradle.internal.api.BaseVariantOutputImpl }
            .forEach { output ->
                var outputFileName = "InterTune-${variant.versionName}-${output.baseName}-${output.versionCode}.apk"
                output.outputFileName = outputFileName
            }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlin {
        jvmToolchain(21)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
            freeCompilerArgs.add("-Xannotation-default-target=param-property")

        }
    }

    tasks.withType<KotlinCompile> {
        if (!name.substringAfter("compile").lowercase().startsWith("full")) {
            exclude("**/*FFmpegScanner.kt")
            exclude("**/*NextRendersFactory.kt")
        } else {
            exclude("**/*FFmpegScannerDud.kt")
            exclude("**/*ffdecoderDud.kt")
        }
    }


    aboutLibraries {
        offlineMode = true

        collect {
            fetchRemoteLicense = false
            fetchRemoteFunding = false
            filterVariants.addAll("release")
            // Libraries built from source rather than taken from Maven, which the plugin cannot see:
            // InnerTubeX's SABR client, compiled into the :sabr module.
            configPath = file("../config")
        }

        export {
            // Remove the "generated" timestamp to allow for reproducible builds
            excludeFields = listOf("generated")
        }

        license {
            // Define the strict mode, will fail if the project uses licenses not allowed
            strictMode = com.mikepenz.aboutlibraries.plugin.StrictMode.FAIL
            // Allowed set of licenses, this project will be able to use without build failure
            allowedLicenses.addAll("Apache-2.0", "BSD-3-Clause", "GNU LESSER GENERAL PUBLIC LICENSE, Version 2.1", "GNU GENERAL PUBLIC LICENSE, Version 3", "GPL-3.0-only", "GPL-3.0-or-later", "EPL-2.0", "MIT", "MPL-2.0", "Public Domain")

            // CameraX's core carries libyuv (Chromium's, a BSD licence, GPL-compatible) for Listen
            // together's QR scanner. Allowed for that library alone, so that no other "BSD License"
            // comes in unseen under the same vague name.
            allowedLicensesMap.put("44d1a25c593283261968a15c8cc213cd", listOf("androidx.camera:camera-core"))

            // jump3r, the Java port of the LAME MP3 encoder behind MP3 downloads (Mp3FileEncoder), says
            // "LGPL v2.1+" in its POM, a name AboutLibraries has no id for. LGPL 2.1 or later may be
            // used under the GPL (its section 3), which is the licence of the app. Allowed for that
            // library alone, by the name its POM gives.
            allowedLicensesMap.put("LGPL v2.1+", listOf("de.sciss:jump3r"))

            // Full license text for license IDs mentioned here will be included, even if no detected dependency uses them.
             additionalLicenses.addAll("apache_2_0", "gpl_2_1") // taglib, ffMpeg in ffMetadataEx
        }

        library {
            duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
            duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
        }
    }

    // for RB
    dependenciesInfo {
        // Disables dependency metadata when building APKs.
        includeInApk = false
        // Disables dependency metadata when building Android App Bundles.
        includeInBundle = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }

    lint {
        lintConfig = file("lint.xml")
    }

    androidResources {
        generateLocaleConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

/**
 * The app's own baseline profile: the classes and methods its start, its tabs, search, the player, the queue and a long
 * playlist run, which Android then compiles ahead of time instead of interpreting them. The rules are written by the
 * generator in :baselineprofile, walked on a device (`./gradlew :app:generateBaselineProfile`, see its build file), kept in
 * src/main/generated/baselineProfiles: committed, so a build (F-Droid's too) reads them and needs no device.
 * The APK carries them compiled in assets/dexopt (BaselineProfileTest guards both).
 */
baselineProfile {
    // One profile for every variant: core and full run the same screens.
    mergeIntoMain = true
    // Never during a build: a release must build where there is no device.
    automaticGenerationDuringBuild = false
    // R8 puts the classes the start needs first in the first dex file (src/main/generated/baselineProfiles/startup-prof.txt):
    // a start reads fewer pages of it, compiled or not.
    dexLayoutOptimization = true
}

androidComponents {
    // BuildConfig.DEV_BUILD (devBuildTypes, at the top) and DISCORD_APPLICATION_ID (discordApplicationId, beside it).
    onVariants { variant ->
        variant.buildConfigFields?.put(
            "DEV_BUILD",
            com.android.build.api.variant.BuildConfigField(
                "boolean", (variant.buildType in devBuildTypes).toString(), "the debug app and the Preview",
            ),
        )
        variant.buildConfigFields?.put(
            "DISCORD_APPLICATION_ID",
            com.android.build.api.variant.BuildConfigField(
                "String", "\"${if (variant.buildType in devBuildTypes) discordApplicationId else ""}\"", "never in a release (discordApplicationId)",
            ),
        )
    }
}

androidComponents {
    // The plugin's own build types, which the generator installs (nonMinifiedRelease) or which time the app
    // (benchmarkRelease): signed with the machine's debug key, never the release key, whatever a release is signed with.
    onVariants(selector().withBuildType("nonMinifiedRelease")) { it.signingConfig.setConfig(android.signingConfigs.getByName("debug")) }
    onVariants(selector().withBuildType("benchmarkRelease")) { it.signingConfig.setConfig(android.signingConfigs.getByName("debug")) }
}

/**
 * Android 15 and later compile an app at its install or update from a profile inside the APK itself
 * (assets/art-profile/baseline.prof, in Android's own format) when the installer brings none of its own: Play brings
 * one, GitHub, F-Droid and Obtainium don't. Without it the app runs uncompiled until the phone's idle maintenance,
 * usually the next night, profileinstaller or not. AGP writes that format already, for its own installs (the dex
 * metadata for Android 12 and later), but doesn't put it in the APK: this does. Android's side: artd's
 * copyAndRewriteEmbeddedProfile, which ART Service tries from Android 15 on (Utils.initReferenceProfile). Older
 * versions get assets/dexopt instead, from profileinstaller on the first start, compiled at the next idle maintenance.
 */
abstract class EmbedArtProfile : DefaultTask() {
    /** AGP's dex metadata for the variant: dex-metadata-map.properties, and a .dm for each range of Android versions. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dexMetadata: DirectoryProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun embed() {
        val folder = dexMetadata.get().asFile
        val map = Properties().apply { FileInputStream(folder.resolve("dex-metadata-map.properties")).use { load(it) } }
        // The one for Android 12 and later, in format 015: the format Android 15 reads.
        val dm = folder.resolve(map.getProperty("31") ?: throw GradleException("No dex metadata for Android 12 in $folder"))
        val out = assets.get().asFile.resolve("art-profile")
        out.deleteRecursively()
        out.mkdirs()
        ZipFile(dm).use { zip ->
            val entry = zip.getEntry("primary.prof") ?: throw GradleException("No primary.prof in $dm")
            zip.getInputStream(entry).use { input -> out.resolve("baseline.prof").outputStream().use { input.copyTo(it) } }
        }
    }
}

androidComponents {
    // The release, and the Preview since it is not debuggable (12 Dec 2026): adb installs it with no profile either, and
    // his phone runs Android 16. Not a debuggable Preview (-PpreviewDebuggable=true): AGP compiles no profile for one.
    val debuggablePreview = providers.gradleProperty("previewDebuggable").orNull == "true"
    for (type in if (debuggablePreview) listOf("release") else listOf("release", "preview")) {
        onVariants(selector().withBuildType(type)) { variant ->
            val name = variant.name.replaceFirstChar { it.uppercase() }
            val embed = tasks.register<EmbedArtProfile>("embed${name}ArtProfile") {
                // Where AGP 8.11's compile<Variant>ArtProfile leaves it: a later AGP that moves it stops the build here.
                dexMetadata.set(layout.buildDirectory.dir("intermediates/dex_metadata_directory/${variant.name}/compile${name}ArtProfile"))
                dependsOn("compile${name}ArtProfile")
            }
            variant.sources.assets?.addGeneratedSourceDirectory(embed, EmbedArtProfile::assets)
        }
    }
}

dependencies {
    implementation(libs.kyant.backdrop)
    implementation(libs.guava)
    implementation(libs.emoji2.emojipicker)
    implementation(libs.zxing.core)
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.coroutines.guava)
    implementation(libs.concurrent.futures)

    implementation(libs.activity)
    implementation(libs.hilt.navigation)
    // hilt-navigation-compose 1.3.0 brings navigation-compose 2.9.0; 2.9.8 carries Google's later fixes to the
    // back gesture in NavHost. #210 ("Cannot transition entry that is not in the back stack") may still happen:
    // prepareForTransition, which throws it, is the same in 2.9.8.
    implementation(libs.navigation.compose)
    implementation(libs.datastore)

    // compose
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.util)
    // Debug only: it brings PreviewActivity with it, exported, and a release has no use for it.
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.animation)
    implementation(libs.compose.reorderable)
    implementation(libs.compose.icons.extended)

    // ui
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)
    implementation(libs.shimmer)
    implementation(libs.glance)
    implementation(libs.glance.material3)

    // material
    implementation(libs.adaptive)
    implementation(libs.material3)
    implementation(libs.palette)

    // viewmodel
    implementation(libs.viewmodel)
    implementation(libs.viewmodel.compose)

    implementation(libs.media3)
    implementation(libs.media3.okhttp)
    implementation(libs.media3.session)
    implementation(libs.media3.workmanager)
    // Lyrics shared as a video: the clip's frames and the song's audio encoded on the phone (LyricsVideo).
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    // The app's own screens in a car: a car draws them from this and nothing else. The second is what
    // the first hands the session to the car with; it comes with it either way, named here to compile against.
    implementation(libs.car.app)
    implementation(libs.media.compat)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)

    implementation(libs.apache.lang3)
    // MP3 files made on the phone (Unreleased.DOWNLOAD_FORMATS, Mp3FileEncoder): LAME's Java port.
    implementation(libs.jump3r)

    implementation(libs.hilt)
    ksp(libs.hilt.compiler)

    coreLibraryDesugaring(libs.desugaring)

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.serialization.json)

    // Runs the recommendation SQL against the real exported Room schema on the JVM, with no
    // emulator. See RecommendationSqlTest.
    testImplementation(libs.junit)
    testImplementation(libs.sqlite.jdbc)
    // The XML pull parser Android itself uses, so the lyrics TTML parser runs in plain JVM tests,
    // where android.util.Xml has no parser behind it. See TtmlInternalNamespaceTest.
    testImplementation(libs.kxml2)
    // YouTube's answers turned into the exceptions the app's client throws, with no network. See
    // WhyStoppedTest.
    testImplementation(libs.ktor.client.mock)

    // modules
    implementation(project(":fingerprint"))
    // AutoMix's analysis, planning and mixing, pure Kotlin like the fingerprint code (Unreleased.AUTOMIX).
    implementation(project(":mix"))
    // The 0.14 recommendations engine's new code, plain Kotlin with no Android (recs/build.gradle.kts).
    implementation(project(":recs"))
    implementation(project(":innertube"))
    implementation(project(":sabr"))
    implementation(libs.ktor.client.okhttp)
    implementation(project(":kugou"))
    implementation(project(":lrclib"))
    implementation(project(":lastfm"))
    // Scrobbling in place of Last.fm, held back for now: Unreleased.LISTENBRAINZ.
    implementation(project(":listenbrainz"))
    implementation(libs.work)

    testImplementation(libs.junit)
    implementation(project(":material-color-utilities"))
    implementation(project(":taglib"))

    // misc
    implementation(libs.aboutlibraries.compose.m3)

    // The baseline profile (baselineProfile block above): installed on the first start by profileinstaller, written by
    // :baselineprofile. That module is only where the rules come from: nothing of it goes into the app.
    implementation(libs.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // sdk24 support
    // Support for N is officially unsupported even it the app should still work. Leave this outside of the version catalog.
    implementation("androidx.webkit:webkit:1.14.0")
}

afterEvaluate {
    dependencies {
        add("fullImplementation", project(":ffMetadataEx"))
    }
}

// Hilt's generated Java is compiled by its own task, which takes the JDK that runs Gradle rather
// than the toolchain above, so a machine whose Gradle runs on 17 failed on "invalid source
// release: 21". Every Java compile here uses the same JDK 21 as the Kotlin, as F-Droid's server does.
tasks.withType<JavaCompile>().configureEach {
    javaCompiler.set(javaToolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(21)) })
}
