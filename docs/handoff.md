# Handoff
Aggiornato: 2026-12-19 (Windows, dopo Linux) · Stato: **AllDown 1.0.10** completa e «Latest» su GitHub (`.msi`, `.deb`, due `.apk`); pacchetto Linux provato e installato. Telefono di prova (Mi A3): 1.0.10. PC Windows dell'utente: `dist/AllDown-1.0.10.msi` pronto (l'utente aveva la 1.0.9: farglielo installare se non l'ha già fatto).

## Next session
Sul **PC Windows con il telefono collegato**. Prompt dell'utente: «segui docs/windows-release.md» (versione 1.0.11: GIF sul telefono e controlli del Convertitore, più ciò che l'utente sceglie dalla lista).

## Next goals (da `docs/da-fare.md`)
1. 1.0.11 da Windows (PC e telefono), poi il `.deb` da Linux con `docs/linux-release.md`.
2. iPhone: `docs/iphone.md`.
3. Stima GIF: fattore 0.235 byte/pixel/fotogramma da due campioni (0.17 cartone, 0.33 video sgranato); su Linux un video sintetico di 5 min: previsti 104,6 MB, veri 48,2 MB.

## Imparato il 2026-12-18 (Windows)
- Errore 429 con i sottotitoli: YouTube blocca la richiesta dei sottotitoli (soprattutto tradotti in automatico) e yt-dlp fa fallire tutto il download; senza sottotitoli va. Le prove automatiche (PC + telefono, decine di analisi in un'ora) possono far scattare il 429 sulla connessione dell'utente: non analizzare YouTube più del necessario nelle prove. Piano approvato in `docs/da-fare.md`.
- Incolla automatico: con un risultato sullo schermo l'app chiede «usarlo al posto di questo video?» (scelta dell'utente); l'analisi non parte mai da sola.
- Finestra per scegliere i file su Windows: `java.awt.FileDialog` (stile classico di Windows), scelta dall'utente; la moderna richiederebbe un pacchetto nuovo.

## Prove automatiche su Windows (chieste dall'utente: non vuole cliccare)
App da `:desktopApp:createDistributable` (`kmp/desktopApp/build/compose/binaries/main/app/AllDown/AllDown.exe`) avviata con `~/.claude/scripts/isolate.sh` (dati usa e getta, l'AllDown vero dell'utente resta intatto), comandata da PowerShell (user32 per clic e finestre, SendKeys, Set-Clipboard, schermate con System.Drawing). Le finestre di sistema (classe `#32770`) si trovano per nome. Alla fine chiudere solo il PID avviato e cancellare le cartelle `/tmp/claude-*/isolate.*` con `cleanup.sh via`.

## Nuova versione
Flusso usato per la 1.0.7: da Linux si crea la release con il `.deb` come «pre-release» (`docs/linux-release.md`), poi da Windows si aggiungono `.msi` e `.apk` e la si segna «Latest» (`docs/windows-release.md`). Alzare `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt`, sempre tre numeri X.Y.Z (l'`.msi` legge solo tre numeri; da lì prendono il numero anche `.deb` e `.apk`) (con lo stesso numero l'`.msi` rifiuta di aggiornare quello installato), rifare `.msi` e `.apk` da Windows e `.deb` da Linux. Nomi in `dist/`: `AllDown-X.Y.Z.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`, `alldown_X.Y.Z_amd64.deb`; poi `gh release create vX.Y.Z` con i quattro file.

## Your turn
Niente in sospeso: alla prossima sessione scegli dall'elenco «Da fare».

## Good to know
- Stime del peso: download da `parseFormats` (filesize, altrimenti tbr × durata; video-only + audio; reel Instagram: dimensione chiesta al server) ed `estimateDownloadBytes` in `core/Options.kt`; convertitore `estimateConvertBytes` in `ConvertState.kt` (video: pixel × 30 fps × bit per pixel della qualità, mai oltre il bitrate della sorgente; audio: bitrate × durata). Tempo previsto: velocità imparate dai download e conversioni reali, salvate nelle impostazioni (`speed_*`).
- Peso sul telefono: `MediaStore`/`OpenableColumns.SIZE` di un file appena pubblicato può essere vuoto o vecchio (la Galleria diceva 447 KB per un MP3 da 646 KB): il peso si legge dal file locale prima di `publish`.
- Prove sul telefono: ogni passo in verticale E orizzontale, il resoconto dice OK/KO per entrambe (regola dell'utente). Un agente via `adb` non riesce a scegliere più file nel selettore di sistema: quella prova la fa l'utente a mano.
- Il selettore file di sistema sul Mi A3 (`documentsui`) va spesso in crash da solo: non è AllDown. Scelta multipla: tenere premuto il primo file.
- Scelta dei file sul PC: finestra del sistema (Windows/GTK) dalla 1.0.9. Le cartelle restano `JFileChooser`.
- Windows: `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21 ./gradlew ...` dentro `kmp/`; Android SDK in `%LOCALAPPDATA%\Android\Sdk`; build pesanti con `~/.claude/scripts/watch.sh --heavy`.
- Linux: copia di lavoro `~/AllDown`; `JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*)`; `fakeroot` e `dpkg-dev` presenti.
- Telefono di prova: Xiaomi Mi A3 (Android 11) via `adb`; app `it.uvd.app`; video in `Movies/AllDown`. Le prove cancellano solo i file che creano.
- Commit con l'email anonima di GitHub già impostata nella cartella; mai email personale, nome utente del PC o seriali nei file.
- Cartella dati interna ancora `UniversalVideoDownloader`, di proposito (chi aggiorna non perde la cronologia).
- Su Windows resta la cartella `.venv` (~800 MB) della vecchia app Python: si cancella solo su richiesta dell'utente.
- `taskkill`/`Stop-Process` sono bloccati: Gradle con `--no-daemon`.
- Scelte approvate: `docs/decisioni.md`; regole tecniche: `docs/spike.md`; aspetto: `docs/mockups/full-app/finale.html`.
