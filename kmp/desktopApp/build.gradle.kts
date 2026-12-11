import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvmToolchain(21)
    jvm()
    sourceSets {
        jvmMain.dependencies {
            implementation(project(":shared"))
            implementation(compose.desktop.currentOs)
            implementation(libs.room.runtime) // AppDatabase extends RoomDatabase
        }
    }
}

// Single source of the version: APP_VERSION in shared/.../AppInfo.kt
val appVersion = Regex("""APP_VERSION\s*=\s*"([^"]+)"""").find(file("../shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt").readText())!!.groupValues[1]

compose.desktop {
    application {
        mainClass = "it.uvd.app.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Universal Video Downloader"
            packageVersion = appVersion
            vendor = "Personale"
            description = "Scarica video da un link, li converte e tiene la cronologia."
            // Engine programs (yt-dlp, FFmpeg, Deno) are NOT bundled: the app downloads and verifies them on first start.
            modules("java.sql", "java.net.http", "java.desktop", "java.instrument", "jdk.unsupported", "java.logging")
            windows {
                iconFile.set(project.file("src/jvmMain/resources/icons/app.ico")) // jpackage also sets the Windows taskbar identity
                perUserInstall = true
                menuGroup = "Universal Video Downloader"
                shortcut = true
                dirChooser = true
                upgradeUuid = "b3f1c1a2-6d0e-4c53-9a47-5e2f8d1c7a90"
            }
            linux { iconFile.set(project.file("src/jvmMain/resources/icons/app-256.png")) }
        }
    }
}
