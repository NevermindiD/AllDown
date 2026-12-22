# Prossima versione: lavoro da fare sul PC Windows (app per PC e per telefono)

Istruzioni per l'agente sul PC Windows. Versione da preparare: la prossima dopo la **1.0.14** (1.0.14 pubblicata da Windows il 2026-12-22 come pre-release, manca il `.deb`). Nota del 2026-12-22: le prove automatiche sul PC funzionano con il permesso `Bash(powershell:*)` aggiunto dall'utente; incollare percorsi con emoji passando da un file UTF-8 (`Get-Content -Encoding UTF8`), non da stdin. Le sezioni sotto descrivono il lavoro fatto per la 1.0.11/1.0.12: riscriverle per la versione nuova.

Prompt dell'utente sul PC Windows, con il telefono collegato: «segui docs/windows-release.md».

## 1. Preparazione
1. Nella cartella del progetto: `git pull origin master`. Se `git status` mostra solo fine riga o permessi, non sono modifiche vere.
2. Primo messaggio all'utente: la lista «Da fare» di `docs/da-fare.md` (regola in CLAUDE.md). Già scelti dall'utente per la 1.0.11: i punti A e B.
   Chiedere quali altri (C, D, E) aggiungere. I dettagli di ogni voce stanno in `docs/da-fare.md`.
3. Telefono di prova collegato con il cavo e «Debug USB» attivo: `adb devices` (`adb` in `%LOCALAPPDATA%\Android\Sdk\platform-tools`).

## 2. Lavoro
| | Cosa | Dove vale | Scelto |
|---|---|---|---|
| A | GIF che non si aprono | telefono | sì |
| B | Controlli quando si sceglie un file nel Convertitore | PC e telefono | sì |
| C | Sottotitoli bloccati da YouTube e attese più lunghe con l'errore 429 (piano già approvato) | PC e telefono | da chiedere |
| D | Cronologia: righe strette, «Completato» a capo | telefono | da chiedere |
| E | Piccoli difetti visti su Linux | PC | da chiedere |

**A. GIF (telefono).** Prima riprodurre il difetto sulla 1.0.10: convertire un video corto in GIF e premere «Apri». Poi:
- `galleryTarget` (`core/Gallery.kt`): `gif` → `image/gif`, cartella `Pictures/AllDown` (oggi cade nel valore di riserva `video/mp4`);
- `MediaStorage.publish` (`androidApp/.../Media.kt`): per le GIF usare la raccolta `MediaStore.Images`, non `Video`; aggiornare anche `galleryNames`;
- controllare che Apri, Condividi e la Cronologia usino il tipo giusto;
- test su `galleryTarget`. Le GIF già salvate dalle versioni vecchie non si correggono: dire all'utente di riconvertirle.

**B. Controlli del Convertitore (PC e telefono).** `ConvertState.setFile` legge già durata, dimensioni e tracce (`MediaInfo`). Usarli per:
- proporre solo i formati che hanno senso per quel file (più file insieme: basta che uno sia adatto, come `modeAvailable`);
- GIF da un video lungo: avviso chiaro con il peso previsto, senza vietarla. La soglia la decide l'utente: proporre 1 minuto;
- nel peso previsto non contare i file che verranno saltati (oggi con GIF, un audio e un video insieme conta anche l'audio).
Con test.

## 3. Versione e installatori
1. `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` → `1.0.11`.
2. Da `kmp/`, con `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21`, sempre con `~/.claude/scripts/watch.sh --heavy`:
   `./gradlew --no-daemon :shared:desktopTest :desktopApp:packageMsi :androidApp:assembleRelease`.
3. In `dist/`: `AllDown-1.0.11.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`; togliere i file della versione prima.

## 4. Prove
Le fa l'agente dove può (metodo in `docs/handoff.md`, «Prove automatiche su Windows»); all'utente solo quelle che richiedono le sue mani, in passi numerati.

**Telefono** (ogni prova in verticale E in orizzontale; cancellare solo i file creati dalle prove)
1. `adb install -r dist/AllDown-arm64.apk`: versione 1.0.11 in Informazioni, cronologia ancora presente.
2. GIF corta (circa 10 s) e GIF lunga (circa 5 min): «Apri» la mostra e si muove; nella Galleria è un'immagine nell'album AllDown.
3. Conversione in MP4 e in MP3: si aprono ancora e finiscono in `Movies/AllDown` e `Music/AllDown`.
4. Convertitore: con un video lungo e formato GIF compare l'avviso; con un file solo audio non si può scegliere «Video».
5. Scaricare un video YouTube e un reel Instagram pubblico: compare il peso previsto e il file si apre.

**PC Windows**
1. Doppio clic sul `.msi`: aggiorna la versione installata, una sola voce AllDown nel menu Start, cronologia presente.
2. Convertitore: stesse prove del telefono (GIF corta e lunga, file solo audio); in più un audio e un video insieme: «Video» selezionabile, l'audio viene saltato con l'avviso.
3. Scaricare un video e premere «Mostra nella cartella»: si apre la cartella con il file selezionato.

Più le prove delle voci C, D, E che sono state fatte.

## 5. Pubblicazione (dopo l'ok dell'utente)
1. `gh release create v1.0.11 --prerelease` con `.msi` e i due `.apk`. Note in italiano come quelle della 1.0.10; riga di Linux con «(in arrivo)».
2. `docs/linux-release.md`: scrivere 1.0.11 come versione da completare e aggiornare le prove. Linux aggiunge il `.deb` e segna la release «Latest».
3. `docs/da-fare.md`: spostare in «Fatte» ciò che è finito, con la data, e aggiungere la voce del `.deb`. Aggiornare `docs/handoff.md` e la versione in cima a questo file.
4. Commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- Non avviare `:desktopApp:run` in primo piano.
