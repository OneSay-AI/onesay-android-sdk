pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.1.10"
        id("org.jetbrains.kotlin.android") version "2.1.10"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.1.10"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.10"
        id("com.android.library") version "8.7.3"
        id("com.android.application") version "8.7.3"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // LiveKit's Android SDK asks for JitPack beside Google and Maven Central (its README, "You'll also need
        // JitPack as one of your repositories"): its audio switch library, com.github.davidliu:audioswitch, is
        // published there. The content filter lets JitPack serve that one group and nothing else.
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.davidliu") }
        }
    }
}

rootProject.name = "onesay-android-sdk"

include(":onesay-control")
include(":onesay-rtc-core")

val androidEnabled = !System.getenv("ANDROID_HOME").isNullOrBlank() ||
    !System.getenv("ANDROID_SDK_ROOT").isNullOrBlank() ||
    providers.gradleProperty("android.enabled").orNull.equals("true", ignoreCase = true)

if (androidEnabled) {
    include(":onesay-rtc-android")
    include(":examples:agent-starter-android")
}
