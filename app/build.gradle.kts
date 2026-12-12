import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.jlees.miweather"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.jlees.miweather"
        minSdk = 26
        targetSdk = 36
        versionCode = 120
        versionName = "1.2.0"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // installs next to the release app: separate package, name and data
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-dev"
        }
        release {
            // 64-bit phones only, as mi. Notes and mi. Browser: the graphics library brings native code per CPU type, and
            // 32-bit phones are old budget models; x86 is emulators
            ndk { abiFilters += listOf("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }


    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Android 13's per-app language: the languages the app has (res/values-<lang>/) listed for it, made from the
    // resources (res/resources.properties names the default, English), so a new translation adds itself
    androidResources { generateLocaleConfig = true }

    // Robolectric tests (Android code in plain unit tests) read the app's resources
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Robolectric reaches into the JDK's internals, which newer JDKs close off unless asked
            // (and in English, US: numbers and times are formatted in the default locale, so the tests mustn't depend on the machine's)
            all { it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED", "-Duser.language=en", "-Duser.country=US") }
        }
    }
}

base.archivesName.set("mi-weather-${android.defaultConfig.versionName}")

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0-rc01")
    implementation("com.materialkolor:material-kolor:5.0.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    // Settings › Forecast › Summary: Gemini Nano on the phone (Android's AICore), as mi. Budget uses it
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
    // finds leaked screens and views while developing; debug builds only, nothing of it reaches a release
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core:1.7.0")
}
