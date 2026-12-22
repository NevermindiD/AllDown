# Handoff
Aggiornato: 2026-12-22 sera (Windows) · Stato: **AllDown 1.0.14** pubblicata come pre-release (`.msi`, due `.apk`); manca il `.deb` da Linux (`docs/linux-release.md`). La 1.0.13 resta «Latest» finché non arriva il `.deb`. Telefono di prova: 1.0.14.

## Next session
- 2026-12-22 pomeriggio: «Accedi a un sito…» su Android (WebView, `LoginActivity.kt`, `auth/SiteLogin.kt`): l'accesso vale solo se c'è il cookie di sessione del sito (`loginCookie`), salvato in `filesDir/site-login.txt` (`SITE_LOGIN_FILE`), etichetta «Accesso fatto nell'app»; `forgetCookies` cancella anche i cookie della WebView. Manca la prova con un accesso vero: la fa l'utente (anche su un altro telefono). Nomi dei cookie di sessione (X `auth_token`, Instagram/TikTok `sessionid`, Facebook `c_user`, Reddit `reddit_session`) non verificati dal vivo: se «Fatto» dice «Nessun accesso trovato» dopo un accesso riuscito, il nome è sbagliato.
- Il telefono di prova perde spesso internet: controllare con `adb shell ping -c 1 8.8.8.8` prima delle prove.
- 2026-12-22 (Windows): fatte e su `master` (non ancora in una versione) le quattro voci scelte: «Mostra nella cartella» che evidenzia il file su Windows (provato dall'utente), GIF con tavolozza + nuova stima (provato sul telefono, verticale/orizzontale), faccine nei nomi dalla finestra GTK (solo test: provare da Linux), `docs/guida-cookie.md`.
- Fatto: release `v1.0.14` (pre-release). Prossimo: `.deb` da Linux con la prova delle faccine; prova dell'utente con un accesso vero sul telefono.
- Windows «Mostra nella cartella»: Explorer seleziona solo col testo esatto `/select,"<percorso>"`; Java riscrive gli argomenti con spazi, quindi si passa da `powershell -EncodedCommand` + .NET `Process.Start`, percorso nella variabile `UVD_SELECT`. Dopo il permesso `Bash(powershell:*)` dato dall'utente, la sessione principale ha potuto comandare l'app e leggere la selezione di Explorer (Shell.Application COM); un sotto-agente invece è stato bloccato lo stesso: le prove sul PC farle dalla sessione principale.
- `assembleRelease` aggiorna `kmp/androidApp/build/outputs/apk/release/`, non `dist/`: per una release copiare/rinominare come in `docs/windows-release.md`.

## Prove su Linux senza installare nulla (2026-12-19)
- `isolate.sh --xvfb` non va (manca `xvfb-run`): `apt-get download` di `xvfb xdotool libxdo3 openbox libobrender32 libobt2 libimlib2t64 xclip`, `dpkg-deb -x` in una cartella temporanea, `LD_LIBRARY_PATH` su quella.
- Java prende la cartella dell'utente dal sistema, non da `HOME`: serve `JAVA_TOOL_OPTIONS=-Duser.home=$HOME`, altrimenti i file finiscono nei Video veri.
- Nella copia isolata Firefox è vuoto: «Accesso con account» → «Nessuno».
- «Mostra nella cartella»: avviare prima `nautilus --gapplication-service` con `DISPLAY` e lo stesso bus dbus; chiuderlo terminando il processo, non con `xdotool windowclose`.

## Fatto il 2026-12-19 sera (1.0.13)
- Copertina con estensione strana: alcuni siti (es. xhamster) danno la miniatura come `…/1280x720.c.jpg.v1626879180`; con `--embed-thumbnail` yt-dlp si ferma su TUTTO il download («The extracted extension ('v1626879180') is unusual and will be skipped for safety reasons»). Ora `DownloadState` riprova una volta con `DownloadOptions.embedThumbnail = false` (come per i sottotitoli) e la riga dice «Scaricato senza copertina: il sito la manda in un formato non sicuro.». Il controllo di sicurezza di yt-dlp resta acceso. Provato dal vivo su PC e telefono.
- Prima la causa era stata scambiata per un problema momentaneo del sito: con yt-dlp lanciato a mano senza `--embed-thumbnail` il video si scaricava. Lezione: confrontare sempre con TUTTI gli argomenti dell'app (`ytDlpFormatArgs` con le opzioni di default: `embedInfo = true`), e chiedere subito il testo di «Mostra dettagli».
- Prove automatiche: l'installazione dell'`.msi` non riesce se AllDown è aperto (resta la versione vecchia): far chiudere l'app prima. In copia isolata la finestra «Sfoglia» delle cartelle va in errore (`Win32ShellFolder2.getDesktop` NPE, dovuto al profilo finto) e «Mostra nella cartella» non evidenzia il file (ma succede anche sull'app vera: voce in lista).

## Fatto il 2026-12-20
- Convertitore sul PC: senza cartella scelta salva nella cartella dei download (impostazione di Scarica o `Video/AllDown`), non accanto al file di partenza (richiesta dell'utente: «tutto nella stessa cartella»); pulsante «Mostra nella cartella» nelle righe convertite (sul telefono «Condividi», che apre la condivisione di Android). Telefono invariato: video `Movies/AllDown`, audio `Music/AllDown`, GIF `Pictures/AllDown`.
- «Finestra di Java nel Convertitore»: falso allarme, `pickFiles` usa già `java.awt.FileDialog` (finestra di Windows); resta `JFileChooser` solo per le cartelle, come deciso.

## Fatto il 2026-12-19 (su `master`, tutto con test)
- PC e telefono: nome del file finito letto da un file (`--print-to-file`), non dallo stdout (perdeva ♡/emoji/accenti → falso «errore» e copie); «Mostra dettagli» mai vuoto; motivo delle analisi fallite nel registro (`failureReason`, cookie nascosti).
- Messaggi chiari: siti che chiedono l'accesso (TikTok), Telegram nascosto dal web (yt-dlp stampa `null` con uscita 0: `noAnalysisJson`), nome file non valido.
- 429: attese 30 s / 1 min / 2 min con testo nella riga; solo sottotitoli bloccati → nuovo download senza sottotitoli.
- Convertitore: controlli sui file scelti (solo audio, video muto, GIF > 60 s, stesso formato, file saltati con motivo); peso GIF senza audio.
- PC: schede (hover arrotondato, anello che non taglia il testo, «Convertitore» su una riga), pulsanti sotto il titolo a fine download, peso di «Migliore Qualità» (ora segue `-S res,vcodec:h264,acodec:aac`), Linux «Mostra nella cartella» con selezione del file (dbus-send, attesa max 2 s: `shortcut:` nel codice).
- Tendina «Controlli di sicurezza» che si richiude; link «di passaggio» (`…/out?url=…`) aperti e controllati sull'indirizzo vero; id del video ripulito nel nome del file (`fileSafeId`).
- Telefono: GIF in `Pictures/AllDown` come `image/gif`; righe della Cronologia (titolo max 2 righe, stato mai spezzato, pulsanti sotto).

## Prove dal vivo del 2026-12-19
- PC (copia isolata) e telefono, verticale e orizzontale: tutto OK dopo le correzioni (Telegram e schede corretti e riprovati).
- Telefono: un video chiamato «Prova ♡ emoji 😀🎉 città» si sceglie dal Convertitore, si converte in MP3 e GIF con il nome intatto, si apre, si trova in Cronologia. Ricerca con emoji OK; la ricerca non ignora maiuscole/minuscole delle lettere accentate («CITTÀ» non trova «città», limite di SQLite LIKE: segnalato all'utente, non in lista).
- Non provati dal vivo: 429 e sottotitoli (non si provocano), link di passaggio fino in fondo (il video di prova ora dà 404), download da X con emoji sul telefono (quel post chiede l'accesso e sul telefono non c'è: vedi idea «DA VALUTARE» in lista).

## Imparato il 2026-12-18 / 19 (Windows)
- Download fallito sul PC dell'utente: registro `%LOCALAPPDATA%\UniversalVideoDownloader\logs\uvd.0.log` («exit 0» = il file c'era ma l'app non lo riconosceva) e `uvd.db`, tabella `download_history`, in sola lettura. Analisi fallita: ora il motivo è nel registro; altrimenti rifarla a mano con `engine/yt-dlp.exe --ignore-config --no-playlist -J <link>`.
- Prove su PC con `isolate.sh`: Firefox non si vede (cambia `APPDATA`); per i siti che chiedono l'accesso rilanciare con il solo `APPDATA` vero. La cartella di download proposta resta quella vera di Windows: scrivere una cartella di prova in «Salva in».
- Telefono: Android non lascia leggere l'accesso dei browser; per i siti con accesso serve un `cookies.txt`. Con adb da Git Bash usare `MSYS_NO_PATHCONV=1` per i percorsi `/sdcard`; nomi con emoji: script `.sh` UTF-8 lanciato con `adb shell sh`. Nel selettore file di sistema i tocchi sulle righe a volte non vanno: usare la ricerca del selettore o DPAD + Invio.
- Errore 429 con i sottotitoli e prove: non analizzare YouTube più del necessario.
- Incolla automatico: con un risultato sullo schermo l'app chiede «usarlo al posto di questo video?»; l'analisi non parte mai da sola.
- Finestra file su Windows: `java.awt.FileDialog` scelta dall'utente, ma il Convertitore usa ancora quella Java (voce in lista).
- `watch.sh --heavy` vuole la stima con l'unità (`5m`). Gli agenti in worktree: le cartelle `.claude/worktrees/` sono escluse in `.git/info/exclude`; dopo il merge si tolgono con `cleanup.sh via` + `git worktree prune`.

## Next goals
1. 1.0.11 da Windows (PC e telefono), poi il `.deb` da Linux.
2. iPhone: `docs/iphone.md`.
3. Stima GIF: fattore 0.235 byte/pixel/fotogramma da due campioni (0.17 cartone, 0.33 video sgranato); su Linux un video sintetico di 5 min: previsti 104,6 MB, veri 48,2 MB.

## Prove automatiche su Windows (chieste dall'utente: non vuole cliccare)
App da `:desktopApp:createDistributable` (`kmp/desktopApp/build/compose/binaries/main/app/AllDown/AllDown.exe`) avviata con `~/.claude/scripts/isolate.sh` (dati usa e getta, l'AllDown vero dell'utente resta intatto), comandata da PowerShell (user32 per clic e finestre, SendKeys, Set-Clipboard, schermate con System.Drawing). Le finestre di sistema (classe `#32770`) si trovano per nome. Alla fine chiudere solo il PID avviato e cancellare le cartelle `/tmp/claude-*/isolate.*` con `cleanup.sh via`.

## Nuova versione
Flusso usato per la 1.0.7: da Linux si crea la release con il `.deb` come «pre-release» (`docs/linux-release.md`), poi da Windows si aggiungono `.msi` e `.apk` e la si segna «Latest» (`docs/windows-release.md`). Alzare `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt`, sempre tre numeri X.Y.Z (l'`.msi` legge solo tre numeri; da lì prendono il numero anche `.deb` e `.apk`) (con lo stesso numero l'`.msi` rifiuta di aggiornare quello installato), rifare `.msi` e `.apk` da Windows e `.deb` da Linux. Nomi in `dist/`: `AllDown-X.Y.Z.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`, `alldown_X.Y.Z_amd64.deb`; poi `gh release create vX.Y.Z` con i quattro file.

## Your turn
Niente in sospeso: alla prossima sessione l'utente sceglie dall'elenco «Da fare».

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
