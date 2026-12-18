# Installatori Windows e Android di una nuova versione

Istruzioni per l'agente sul PC Windows. Si usano quando su GitHub c'è già la release `vX.Y.Z` con il pacchetto Linux
(segnata come «pre-release») e mancano `.msi` e `.apk`. Ultima versione completata: **1.0.10** (2026-12-18, creata da Windows come pre-release; Linux aggiunge il `.deb`). Alla prossima, aggiornare questo numero. (La release `v1.0.6` è stata cancellata: la 1.0.7 la sostituisce.)

Prompt dell'utente sul PC Windows: «segui docs/windows-release.md».

## Passi
1. Nella cartella del progetto: `git pull origin master`. Se `git status` mostra solo fine riga o permessi, non sono modifiche vere.
2. `grep APP_VERSION kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` deve dire `1.0.7`.
3. Da `kmp/`, con `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21`, sempre con `~/.claude/scripts/watch.sh --heavy`:
   `./gradlew --no-daemon :shared:desktopTest :desktopApp:packageMsi :androidApp:assembleRelease`.
   In `dist/`: `AllDown-1.0.7.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`; togliere i file della 1.0.5.
4. Provarli con l'utente (passi numerati):
   - Windows: doppio clic sul `.msi`; deve aggiornare la 1.0.5 installata (una sola voce AllDown nel menu Start, cronologia presente).
   - Convertitore: «Scegli file», un audio e un video insieme (Ctrl + clic). «Video» deve essere selezionabile; «Altre opzioni» →
     «Togli l'audio» → Converti: il video esce muto, l'audio viene saltato con «Questo file non ha il video o l'audio richiesto: saltato.».
   - Scarica: incollare un reel Instagram pubblico e premere Analizza; nella tendina Qualità ogni voce deve dire «circa … MB» e sopra «Scarica» deve comparire «Peso previsto».
   - Telefono (Xiaomi Mi A3, Android 11, collegato con il cavo USB e «Debug USB» attivo): installare sopra il vecchio con
     `adb install -r dist/AllDown-arm64.apk` (`adb` in `%LOCALAPPDATA%\Android\Sdk\platform-tools`); se il telefono non è collegato,
     dare all'utente i passi per copiare l'`.apk` sul telefono e aprirlo. L'app deve aprirsi con il nome AllDown e la cronologia di prima.
     Poi ripetere sul telefono la prova del Convertitore (un audio e un video insieme) e del reel Instagram (peso nella tendina Qualità).
5. Se va tutto bene:
   ```
   gh release upload v1.0.7 dist/AllDown-1.0.7.msi dist/AllDown-arm64.apk dist/AllDown-armeabi-v7a.apk
   gh release view v1.0.7 --json body -q .body > notes.md   # togliere le due «(in arrivo)» e salvare (file temporaneo, non committarlo)
   gh release edit v1.0.7 --notes-file notes.md --prerelease=false --latest
   ```
6. In `docs/da-fare.md` spostare in «Fatte» la voce, con la data; commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- Non avviare `:desktopApp:run` in primo piano.
