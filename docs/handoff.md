# Handoff
Aggiornato: 2026-12-17 (Windows) · Stato: sul `master` (non ancora in una release) ci sono le novità del 2026-12-17: Convertitore del telefono sistemato, stima del peso, Convertitore con più file e «Togli l'audio», tendina della velocità. Ultima release pubblicata: `v1.0.3`.

## Next session
1. `git pull origin master`.
2. Primo messaggio all'utente: la lista «Da fare» di `docs/da-fare.md` (regola in CLAUDE.md), poi si fa solo ciò che sceglie.
3. Prompt dell'utente: «continua dal file docs/handoff.md».

## Next goals (da `docs/da-fare.md`)
1. Prove rimaste sul telefono (Mi A3 via `adb`, sempre in verticale E orizzontale): «Converti» due volte sugli stessi file (fix in `AndroidMediaConverter`: la copia scelta non si cancella più dopo la conversione, la pulisce `clearCache` dopo un giorno); tendina velocità e parte bassa di Scarica in orizzontale.
2. PC: provare il Convertitore nuovo (JFileChooser a scelta multipla in `DesktopConvertHost.pickFiles`, `-an` vero con FFmpeg). Non avviare `:desktopApp:run` in primo piano: farlo provare all'utente o con `isolate.sh`.
3. Nuova versione (es. 1.0.4) per Windows, Linux e telefono: vedi sotto.
4. Proposte da chiedere all'utente: peso previsto che cala con «Togli l'audio» (`estimateConvertBytes` in `ConvertState.kt`); voci doppie nella lista Qualità.
5. iPhone: `docs/iphone.md` su un iPhone vero.

## Nuova versione
Alzare `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` (con lo stesso numero l'`.msi` rifiuta di aggiornare quello installato), rifare `.msi` e `.apk` da Windows e `.deb` da Linux. Nomi in `dist/`: `AllDown-X.Y.Z.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`, `alldown_X.Y.Z_amd64.deb`; poi `gh release create vX.Y.Z` con i quattro file.

## Your turn
Niente in sospeso: alla prossima sessione scegli dall'elenco «Da fare».

## Good to know
- Stime del peso: download da `parseFormats` (filesize, altrimenti tbr × durata; video-only + audio) ed `estimateDownloadBytes` in `core/Options.kt`; convertitore `estimateConvertBytes` (fattori video 1.0/0.6/0.35 stimati a occhio). Misurato sul telefono: download +5%, MP3 +0.4%.
- Il selettore file di sistema sul Mi A3 (`documentsui`) va spesso in crash da solo: non è AllDown. Scelta multipla: tenere premuto il primo file.
- Windows: `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21 ./gradlew ...` dentro `kmp/`; Android SDK in `%LOCALAPPDATA%\Android\Sdk`; build pesanti con `~/.claude/scripts/watch.sh --heavy`.
- Linux: copia di lavoro `~/AllDown`; `JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*)`; `fakeroot` e `dpkg-dev` presenti.
- Telefono di prova: Xiaomi Mi A3 (Android 11) via `adb`; app `it.uvd.app`; video in `Movies/AllDown`. Le prove cancellano solo i file che creano.
- Commit con l'email anonima di GitHub già impostata nella cartella; mai email personale, nome utente del PC o seriali nei file.
- Cartella dati interna ancora `UniversalVideoDownloader`, di proposito (chi aggiorna non perde la cronologia).
- Su Windows resta la cartella `.venv` (~800 MB) della vecchia app Python: si cancella solo su richiesta dell'utente.
- `taskkill`/`Stop-Process` sono bloccati: Gradle con `--no-daemon`.
- Scelte approvate: `docs/decisioni.md`; regole tecniche: `docs/spike.md`; aspetto: `docs/mockups/full-app/finale.html`.
