# Completare la 1.0.15 dal PC Windows (app per PC e per telefono)

Istruzioni per l'agente sul PC Windows. Stato al 2026-12-23 sera: la **1.0.15** su GitHub ha tutti e quattro i file ed è ancora pre-release. Telefono provato; sul PC mancano le prove con i clic (sezione 3, PC), che l'agente non ha potuto fare in automatico: le fa l'utente, poi si segna «Latest» (solo l'ultimo comando della sezione 4). Le note sono già aggiornate.

Prompt dell'utente sul PC Windows, con il telefono collegato: «segui docs/windows-release.md».

## 1. Preparazione
1. Nella cartella del progetto: `git pull origin master`. Se `git status` mostra solo fine riga o permessi, non sono modifiche vere.
2. `grep APP_VERSION kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` deve dire `1.0.15`: non va cambiata.
3. Telefono di prova collegato con il cavo e «Debug USB» attivo: `adb devices` (`adb` in `%LOCALAPPDATA%\Android\Sdk\platform-tools`).

## 2. Installatori
1. Da `kmp/`, con `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21`, sempre con `~/.claude/scripts/watch.sh --heavy 10m <log> --`:
   `./gradlew --no-daemon :shared:desktopTest :desktopApp:packageMsi :androidApp:assembleRelease`. Su Linux: 384 test, 0 falliti.
2. `.msi` in `kmp/desktopApp/build/compose/binaries/main/msi/`, `.apk` in `kmp/androidApp/build/outputs/apk/release/`: copiarli in `dist/` con i nomi scritti sopra e togliere quelli della 1.0.14.

## 3. Prove
Le fa l'agente dove può (metodo in `docs/handoff.md`); all'utente solo quelle che richiedono le sue mani, in passi numerati. File di prova propri; alla fine cancellare solo quelli.

**PC Windows** (mai provata lì nessuna di queste correzioni; prima le prove in copia isolata, poi l'installazione)
1. Chiudere AllDown, doppio clic sul `.msi`: Informazioni dice 1.0.15, una sola voce nel menu Start, cronologia presente.
2. Convertitore, file già esistente → «Sostituisci», poi «Annulla» a metà: il vecchio file è intatto e non resta nessun `*.alldown-part-*`.
3. Come sopra, ma lasciando finire: il file viene sostituito. Ripetere con il vecchio file aperto in un programma che lo blocca: messaggio «Non riesco a salvare il file al suo posto…» e vecchio file intatto (lo spostamento su un file aperto si comporta in modo diverso da Linux).
4. «Scegli file» con 5 o più video insieme: 2 in corso, le altre «In attesa»; annullarne una in attesa e una in corso. Doppio clic su «Converti»: nessuna riga doppia.
5. Insieme `z.mp4` e `z.mkv` verso MP4: nessuno dei due originali viene toccato. Insieme un audio (per primo) e un video: resta «Video».
6. Audio mono in OPUS a 320 kbps e in OGG a 320 kbps: riescono.
7. Scaricare un video lungo: la riga dice «Video» e poi «Audio»; annullandolo non restano `.part` né la copertina. «Mostra nella cartella» evidenzia ancora il file.
8. «Accesso con account»: con un browser rilevato da solo ma non leggibile l'analisi riesce lo stesso; nel registro nessun percorso dei cookie.

**Telefono** (in verticale E in orizzontale)
1. `adb install -r dist/AllDown-arm64.apk`: 1.0.15 in Informazioni, cronologia ancora presente. Mai disinstallare: cancellerebbe i dati.
2. «Accedi a un sito…» aperto, girare il telefono: l'elenco resta aperto.
3. Scaricare un video, annullarne un altro a metà (`adb shell ls /sdcard/Android/data/it.uvd.app/files/downloads/` vuota), convertire un file.
4. Se l'utente vuole: accesso vero a un sito (voce in `docs/da-fare.md`).

Un difetto nuovo si corregge con il suo test. Se cambia il codice dell'app, il `.deb` della 1.0.15 non è più uguale: dirlo all'utente e fare una 1.0.16.

## 4. Pubblicazione (l'utente ha già detto sì alla 1.0.15; solo se le prove vanno bene)
```
gh release upload v1.0.15 dist/AllDown-1.0.15.msi dist/AllDown-arm64.apk dist/AllDown-armeabi-v7a.apk
gh release view v1.0.15 --json body -q .body > notes.md   # togliere i due «(in arrivo)» e l'avviso in cima
gh release edit v1.0.15 --notes-file notes.md --prerelease=false --latest
```
Poi cancellare `notes.md`, aggiornare `docs/da-fare.md`, `docs/handoff.md` e la versione in cima a questo file e a `docs/linux-release.md`; commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- `kmp/keystore.properties` e la chiave di firma non si committano mai.
- Non avviare `:desktopApp:run` in primo piano.
