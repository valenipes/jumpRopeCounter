// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
}

// Reads the app version from app/version.properties (see its comments for the
// stable / pre-release channel convention) and exposes it to the :app module.
val versionProps = java.util.Properties().apply {
    file("app/version.properties").inputStream().use { stream -> load(stream) }
}

// Expose the version to the :app module via the root project's extra properties
// (in Gradle 8 Kotlin DSL `gradle` does not expose `ext`/`extraProperties`).
// The app module reads them with rootProject.ext["appVersionCode"] etc.
ext["appVersionCode"] = versionProps.getProperty("appVersionCode").toInt()
ext["appVersionName"] = versionProps.getProperty("appVersionName")