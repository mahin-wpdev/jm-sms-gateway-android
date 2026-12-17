plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.jmbroadband.smsgateway"
    compileSdk = 35
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        val currentCertPin = providers.gradleProperty("CERT_PIN_CURRENT").orElse("BD5D08CCABDDBEE999768F4212C10A940C9BFCDED1ECB1D907A02562B1863069").get()
        val backupCertPin = providers.gradleProperty("CERT_PIN_BACKUP").orElse("").get()
        val githubRepository = providers.gradleProperty("GITHUB_REPOSITORY").get()
        val fallbackTag = providers.gradleProperty("APP_VERSION_FALLBACK_TAG").get()
        buildConfigField("String", "CERT_PIN_CURRENT", "\"$currentCertPin\"")
        buildConfigField("String", "CERT_PIN_BACKUP", "\"$backupCertPin\"")
        buildConfigField("String", "GITHUB_REPOSITORY", "\"$githubRepository\"")
        applicationId = "com.jmbroadband.smsgateway"
        minSdk = 26
        targetSdk = 35
        val releaseTag = System.getenv("GITHUB_REF_NAME") ?: System.getenv("APP_VERSION_TAG") ?: fallbackTag
        val releaseParts = Regex("^v?([0-9]+[.][0-9]+[.][0-9]+)[+]([0-9]+)$").matchEntire(releaseTag)
        versionCode = releaseParts?.groupValues?.get(2)?.toInt()
            ?: fallbackTag.substringAfterLast('+').toIntOrNull()
            ?: throw GradleException("APP_VERSION_FALLBACK_TAG must end with +<versionCode>.")
        versionName = releaseParts?.groupValues?.get(1)
            ?: fallbackTag.removePrefix("v").substringBefore('+')
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("ANDROID_KEYSTORE_PATH")
            val releaseRequested = gradle.startParameter.taskNames.any {
                it.contains("release", ignoreCase = true)
            }
            if (ks.isNullOrBlank() || !file(ks).isFile ||
                System.getenv("ANDROID_KEYSTORE_PASSWORD").isNullOrBlank() ||
                System.getenv("ANDROID_KEY_ALIAS").isNullOrBlank() ||
                System.getenv("ANDROID_KEY_PASSWORD").isNullOrBlank()) {
                if (releaseRequested) {
                    throw GradleException("assembleRelease requires ANDROID_KEYSTORE_PATH, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD.")
                }
            } else {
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
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.security:security-crypto:1.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
