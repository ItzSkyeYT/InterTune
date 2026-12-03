/*
 * The 0.14 recommendations engine's new code: plain Kotlin, no Android, no JVM-only API in src/main, and no
 * dependency at all, so the module can move to a Kotlin Multiplatform core unchanged (his rule of 2 Dec 2026,
 * experiments/features/kmp/PLAN.md). The app uses it as a library. PlainKotlinTest holds the rule.
 */
plugins {
    kotlin("jvm")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit)
}
