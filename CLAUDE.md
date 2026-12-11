# Universal Video Downloader — istruzioni per l'agente

App **AllDown** (Kotlin Multiplatform + Compose, yt-dlp, FFmpeg, SQLite) per Windows, Linux e Android: analizza un link
video, scegli la qualità e scarica; include un convertitore e una cronologia locale. Il codice deve funzionare su tutte e tre.
La vecchia app Python è stata ritirata il 2026-12-11 (task 13.4): resta solo nella storia git.

## Prima di fare qualsiasi cosa
0. `docs/da-fare.md` — modifiche chieste dall'utente. A OGNI avvio o ripresa della sessione, come primo messaggio, elenca all'utente le voci «Da fare» e chiedigli quali fare: decide lui. Aggiungi le nuove richieste e sposta in «Fatte» (con data) ciò che completi.
1. `docs/PROGRESS.md` — piano a fasi e stato dei task.
2. `docs/ANALISI.md` — descrizione dei problemi (codici `D1`, `P3`, … citati nei task).
3. `docs/specifica.md` — specifica originale; vince sul codice in caso di dubbio.
4. `docs/refactor/full-app/analysis.md` e `docs/decisioni.md` — rifacimento in corso (fasi 9-15).

## App Kotlin (`kmp/`)
Rifacimento in Kotlin Multiplatform (Compose): moduli `shared` (logica e schermate), `desktopApp` (Windows/Linux), `androidApp`. Comandi, sempre da `kmp/` e con `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21`:
```
./gradlew --no-daemon :shared:desktopTest      # test Kotlin
./gradlew --no-daemon :desktopApp:packageMsi   # installatore Windows -> dist/
./gradlew --no-daemon :androidApp:assembleRelease   # APK firmati -> dist/
```
- `:desktopApp:run` apre la GUI: NON lanciarlo in primo piano.
- Build e test pesanti sempre con `~/.claude/scripts/watch.sh --heavy <stima> <log> -- <comando>`.
- Telefono di prova: Xiaomi Mi A3 (Android 11), `adb` in `%LOCALAPPDATA%\Android\Sdk\platform-tools`, id `<seriale>`; emulatore `uvd_phone`.
- `kmp/keystore.properties` e le chiavi di firma non si committano mai.
- Regole tecniche: `docs/spike.md`; scelte approvate: `docs/decisioni.md`.

## Regole
- **Il progetto è pubblico** (GitHub `NevermindiD/AllDown`, remote `origin`): mai email personale, nome utente del PC, seriali, percorsi personali o dati dell'utente nei file o nei commit. Commit solo con l'email anonima già impostata in questa cartella (`git config user.email`). Il vecchio progetto privato (remote `privato`, ramo `master-privato`) è solo archivio: non ci si lavora e non si fa push.
- Interfaccia e documentazione in **italiano**; codice, nomi e commenti brevi in **inglese**.
- Un task alla volta, nell'ordine di `docs/PROGRESS.md`; ogni correzione arriva con il suo test.
- Mai lavoro pesante (rete, FFmpeg, disco) nel thread della UI: sempre `Dispatchers.IO` o simili.
- Mai percorsi di sistema fissi: usare gli helper di piattaforma.
- Nessun errore ignorato in silenzio: almeno un avviso nel registro.
- Mai cookie, credenziali o percorsi dei cookie nei log o in cronologia.
- Il programma non deve aggirare DRM o protezioni di accesso (specifica §7.2).
- Pacchetti nuovi solo se elencati in «Pacchetti approvati» di `docs/PROGRESS.md`.
- I test non devono toccare i dati veri dell'utente né usare la rete (yt-dlp e FFmpeg sempre finti).
- Non avviare la GUI in primo piano (`:desktopApp:run`): nessuno può chiuderla.
