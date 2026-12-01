pluginManagement {
    repositories {
        if (providers.gradleProperty("local").orNull != "true") google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.0.21"
        id("org.jetbrains.kotlin.jvm") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
        id("com.google.devtools.ksp") version "2.0.21-1.0.28"
    }
}
dependencyResolutionManagement {
    repositories {
        if (providers.gradleProperty("local").orNull != "true") google()
        mavenCentral()
    }
}
rootProject.name = "HeartbeatHabit"

// :core is plain Kotlin (heartbeat rules, stats, ring geometry) and builds anywhere.
include(":core")

// Pass -Plocal=true where the Android SDK / Google Maven is unreachable:
// only :core (plain Kotlin) is built and tested.
if (providers.gradleProperty("local").orNull != "true") {
    include(":app")
}
