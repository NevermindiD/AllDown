# Universal Video Downloader — progetto Kotlin Multiplatform

Progetto vuoto (task 10.1): una finestra desktop e un APK Android che mostrano solo il titolo.
Moduli: `shared` (interfaccia Compose comune), `desktopApp` (Windows/Linux/macOS), `androidApp`.

## Comandi (dalla cartella `kmp/`, con JDK 21)
- Test: `./gradlew :shared:allTests`
- Android (APK in `androidApp/build/outputs/apk/debug/`): `./gradlew :androidApp:assembleDebug`
- Desktop, apre la finestra: `./gradlew :desktopApp:run`
- Desktop, programma pronto in `desktopApp/build/compose/binaries/`: `./gradlew :desktopApp:createDistributable`
- Prima volta: creare `local.properties` con `sdk.dir=C:\Users\<utente>\AppData\Local\Android\Sdk` (non versionato).

## Versioni (stabili al 2026-12-10)
Kotlin 2.5.0, Compose Multiplatform 1.12.2, Android Gradle Plugin 9.5.3, Gradle 9.6.0, JDK 21, minSdk 26, compileSdk/targetSdk 37.
- Compose + Kotlin: https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html
- AGP 9.5 (Gradle minimo 9.6.0, API massima 37, JDK 17+): https://developer.android.com/build/releases/gradle-plugin
- Compose 1.13.0 richiede compileSdk 37.1, non installato qui: per questo si usa la 1.12.2.
