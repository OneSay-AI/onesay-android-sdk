plugins {
    id("org.jetbrains.kotlin.jvm") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("org.jetbrains.kotlin.plugin.serialization") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
    id("com.android.library") apply false
    id("com.android.application") apply false
}

allprojects {
    group = "com.onesay.sdk"
    version = providers.gradleProperty("onesaySdkVersion").orElse("0.1.0").get()
}
