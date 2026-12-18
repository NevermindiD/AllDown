import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Same version as the desktop app: APP_VERSION in shared/.../AppInfo.kt; versionCode 1.0.5 -> 1000005 (always grows)
val appVersion = Regex("""APP_VERSION\s*=\s*"([^"]+)"""").find(file("../shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt").readText())!!.groupValues[1]
val appVersionCode = appVersion.split('.').map(String::toInt).let { (a, b, c) -> a * 1_000_000 + b * 1_000 + c }

android {
    namespace = "it.uvd.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "it.uvd.app"
        minSdk = 29 // MediaStore folders (Movies/, Music/) need Android 10
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
    }
    // Local release key (kmp/keystore.properties, never committed); without it the release APK stays unsigned.
    val keys = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.reader()?.use(::load) }
    signingConfigs {
        if (keys.isNotEmpty()) create("release") {
            storeFile = file(keys.getProperty("storeFile")); storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias"); keyPassword = keys.getProperty("keyPassword")
        }
    }
    buildTypes {
        // Minify/shrink stay OFF: not validated on a real phone (youtubedl-android, Room and serialization need keep rules).
        release { signingConfig = signingConfigs.findByName("release") }
    }
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); isUniversalApk = false } }
    packaging { jniLibs { useLegacyPackaging = true } } // spike 10.3: youtubedl-android needs extracted native libs
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.coroutines.core)
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation(compose.foundation)
    implementation(libs.coroutines.android)
    implementation(libs.room.runtime) // AppDatabase extends RoomDatabase
    implementation("androidx.activity:activity-compose:1.10.1")
    testImplementation("junit:junit:4.13.2")
}
