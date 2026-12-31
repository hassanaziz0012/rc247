import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The release key stays out of git. Without it, release builds are signed with this computer's
// debug key, and only install over builds signed with that same key.
val keystore = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Raise this for each release, then run android/release.sh. `-PappVersion=` and `-PupdateUrl=` are for tests.
val appVersion = providers.gradleProperty("appVersion").getOrElse("1.3.1")

android {
    namespace = "me.hassandev.rc247"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "me.hassandev.rc247"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 100 + part.toInt() } // 1.2.3 is 10203
        versionName = appVersion
        // A copy that installs next to the real app, for tests/phone.py.
        providers.gradleProperty("appSuffix").orNull?.let { applicationIdSuffix = it }
        val updateUrl = providers.gradleProperty("updateUrl")
            .getOrElse("https://api.github.com/repos/hassanaziz0012/rc247/releases/latest")
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
    }

    signingConfigs {
        if (!keystore.isEmpty) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // scripts/screenshots.sh
    testImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.work:work-testing:2.12.0")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
}
