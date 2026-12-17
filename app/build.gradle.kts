plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.jmbroadband.smsgateway"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.jmbroadband.smsgateway"
        minSdk = 26
        targetSdk = 35
        val releaseTag = System.getenv("GITHUB_REF_NAME") ?: System.getenv("APP_VERSION_TAG") ?: "v0.1.6+7"
        val releaseParts = Regex("^v?([0-9]+[.][0-9]+[.][0-9]+)[+]([0-9]+)$").matchEntire(releaseTag)
        versionCode = releaseParts?.groupValues?.get(2)?.toInt() ?: 7
        versionName = releaseParts?.groupValues?.get(1) ?: "0.1.6"
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!ks.isNullOrBlank()) {
                storeFile = file(ks)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin {
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
}
dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
