import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.jumpropecounter"
    compileSdk = 35

    // Version is provided by the root build.gradle.kts (app/version.properties)
    defaultConfig {
        applicationId = "com.jumpropecounter"
        minSdk = 24
        targetSdk = 35
        versionCode = rootProject.ext["appVersionCode"] as Int
        versionName = rootProject.ext["appVersionName"] as String

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )

            // Signing for the official channel: credentials are read from
            // app/keystore.properties (git-ignored, see keystore.properties.example).
            // If the file is missing the release APK is left unsigned (test builds
            // can still be installed, but Play Store / users must not install it).
            val keystorePropsFile = rootProject.file("app/keystore.properties")
            if (keystorePropsFile.exists()) {
                val keystoreProps = Properties()
                keystorePropsFile.inputStream().use { stream -> keystoreProps.load(stream) }
                signingConfigs {
                    create("official") {
                        storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                        storePassword = keystoreProps.getProperty("storePassword")
                        keyAlias = keystoreProps.getProperty("keyAlias")
                        keyPassword = keystoreProps.getProperty("keyPassword")
                    }
                }
                signingConfig = signingConfigs.getByName("official")
            }
        }
    }

    // Build channels:
    //   - dev:    testing channel, separate application ID so it can be installed
    //             alongside the official app. (Named "dev" because the Android
    //             plugin forbids flavor names starting with "test".)
    //   - stable: official channel (Play Store / public distribution).
    flavorDimensions += "channel"
    productFlavors {
        create("dev") {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        create("stable") {
            // Official channel: application ID stays com.jumpropecounter
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.viewpager2:viewpager2:1.0.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}