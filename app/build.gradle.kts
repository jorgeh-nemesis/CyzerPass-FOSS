import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 1. Load keystore properties from app/ directory
val keystoreProperties = Properties()
val keystorePropertiesFile = file("keystore.properties")

if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { stream ->
        keystoreProperties.load(stream)
    }
}

android {
    namespace = "com.cyzer.cyzerpass"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cyzer.cyzerpass"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    signingConfigs {
        create("release") {
            val ksFile = file("release.keystore")

            // Only configure signing if the keystore + credentials are present.
            // F-Droid's build servers do NOT have these files — they build from
            // clean source and sign with their own key. Falling back to no
            // signing config here (instead of throwing) lets the release build
            // type still compile successfully on F-Droid's infra, while local/
            // CI builds that DO have keystore.properties are signed exactly as
            // before.
            if (keystorePropertiesFile.exists() && ksFile.exists()) {
                val storePass = keystoreProperties.getProperty("RELEASE_STORE_PASSWORD")
                val alias = keystoreProperties.getProperty("RELEASE_KEY_ALIAS")
                val keyPass = keystoreProperties.getProperty("RELEASE_KEY_PASSWORD")

                if (storePass.isNullOrEmpty() || alias.isNullOrEmpty() || keyPass.isNullOrEmpty()) {
                    throw GradleException("Signing Error: One or more RELEASE_* keys in keystore.properties are missing or empty.")
                }

                storeFile = ksFile
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Same reasoning: only attach the release signing config when it's
            // actually usable. On F-Droid's servers this resolves to null and
            // Gradle produces an unsigned release APK, which F-Droid then signs
            // with its own key. Locally / in your own CI (with keystore.properties
            // present) this still resolves to the fully signed config as before.
            signingConfig = if (keystorePropertiesFile.exists()) signingConfigs.getByName("release") else null
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.biometric)
    implementation(libs.zxing.core) {
        exclude(group = "io.opencensus")
    }
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.google.gson)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.reorderable)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}