// What the phone and the watch say to each other, in plain Kotlin: no Android, no threads, no
// sockets. Each side hands it bytes and gets bytes and events back, so all of it runs in tests on
// the PC without Bluetooth, and the phone app and the watch app share one copy.
plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit)
}
