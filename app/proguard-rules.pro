# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

## Kotlin Serialization
# Keep `Companion` object fields of serializable classes.
# This avoids serializer lookup through `getDeclaredClasses` as done for named companion objects.
-if @kotlinx.serialization.Serializable class **
-keepclasseswithmembers class <1> {
    static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclasseswithmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable objects.
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclasseswithmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# @Serializable and @Polymorphic are used at runtime for polymorphic serialization.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontwarn javax.servlet.ServletContainerInitializer
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
-dontwarn org.slf4j.impl.StaticLoggerBinder

## Rules for NewPipeExtractor
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.engine.** { *; }
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**

## Logging (does not affect Timber)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    ## Leave in release builds
    #public static int i(...);
    #public static int w(...);
    #public static int e(...);
}

## OuterTune required modules
-keep class wah.mikooomich.ffMetadataEx.** { *; }
-keep class com.kyant.taglib.** { *; }

## Quality of life for logs
-keepclasseswithmembernames class com.dd3boh.outertune.playback.**
-keepclasseswithmembernames class com.dd3boh.outertune.utils.scanners.**

## MP3 files (Mp3FileEncoder): jump3r's command line and its javax.sound wrapper are never used, and need classes Android lacks
-dontwarn javax.sound.**
-dontwarn java.beans.**

## The same APK from every build: F-Droid builds each release again and publishes ours only if its build
## matches it byte for byte. From the same inputs, on one thread, R8 8.11 found in one run that the engine's
## row size is always 20 and wrote 20 wherever it is read, and in the next run did not (0.13's third release
## candidate, 28 Nov 2026): the rows' code came out different, and with it whether a comparator of Lanes.kt's
## quotas joined R8's class of merged comparators. Kept, the field is read as it is in every build.
## SteadyProfileTest checks that the field still has this name.
-keepclassmembers,allowshrinking,allowobfuscation class com.dd3boh.outertune.engine.EngineParams {
    int rowSize;
}

## Lyrics videos on Android 7 to 11 (#513): R8 joined these two with classes that have nothing to do with them, and read the field
## they shared back as LogSessionId, which Android has only from 12 on, so no video could be made there with the released app
## (NoClassDefFoundError; a debug build, which R8 doesn't touch, made one). Kept apart, the field stays what it is.
## LyricsVideoOldAndroidTest checks that both still have it.
-keep,allowshrinking,allowobfuscation class androidx.media3.transformer.DefaultAssetLoaderFactory { *; }
-keep,allowshrinking,allowobfuscation class androidx.media3.transformer.ExoPlayerAssetLoader$Factory { *; }
