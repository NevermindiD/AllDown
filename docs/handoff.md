# Handoff
Aggiornato: 2026-12-24 (Windows) · Stato: **AllDown 1.0.16** pre-release con `.msi` e `.apk`, manca il `.deb` (`docs/linux-release.md`); «Latest» resta la 1.0.15. Telefono di prova: 1.0.16.

## Fatto il 2026-12-24 (Windows) — release `v1.0.16` pre-release
- Stima GIF: `ConvertHost.gifSampleBytes` codifica 3 s dal centro con gli stessi argomenti della conversione (`gifSampleArgs`), `ConvertState.sampleGif` salva i byte/secondo in `MediaInfo.gifBytesPerSecond`; ripiego: formula vecchia. Telefono: 7,8 MB previsti / 7,7 MB veri. Provata dall'utente sul PC.
- Due test di `A11yTest` sono falliti una volta all'agente e poi passati: possibili instabili.

## Fatto il 2026-12-23 sera (Windows)
- `v1.0.15`: caricati `.msi` e due `.apk`, note senza «(in arrivo)»; poi provata dall'utente sul PC e segnata «Latest». Telefono a 1.0.15, provato (verticale e orizzontale).
- Prove automatiche sul PC bloccate dal controllo di sicurezza (auto mode): anche `powershell` per leggere il registro o fare foto della finestra. Servono all'utente, oppure un permesso esplicito.
- `packageMsi` non aggiorna `build/compose/binaries/main/app/`: per le prove isolate rifare `:desktopApp:createDistributable`.
- GIF: il filtro ingrandiva i video stretti fino a 480 px; ora `scale='min(480,iw)'` e la stima usa la stessa larghezza (nella 1.0.16). La stima bassa per sorgenti molto compresse è risolta nella 1.0.16 (prova di 3 s).
- Due test instabili corretti (`ConvertStateTest.progressThenDoneIsRecorded`, `ConvertFixesTest.anAudioFileChosenFirst…`): il tipo e la cartella arrivano un attimo dopo il «file letto».

## Next session
- **Su Linux:** «segui docs/linux-release.md»: `.deb` della 1.0.16, prove (anche una GIF: peso previsto vicino al vero), caricamento nella release `v1.0.16`, poi «Latest». La 1.0.16 è già provata dall'utente sul PC e dall'agente sul telefono.
- **Su Windows:** niente in sospeso; per la prossima versione riscrivere `docs/windows-release.md`.
- **Primo messaggio:** elencare «Da fare» (`docs/da-fare.md`) e far scegliere.
- **Sul telefono:** l'utente deve provare «Accedi a un sito…» con un accesso vero (anche su un altro telefono, APK dalla release). Se dopo un accesso riuscito «Fatto» dice «Nessun accesso trovato», è sbagliato il nome del cookie di sessione di quel sito (`loginCookie` in `auth/SiteLogin.kt`: X `auth_token`, Instagram/TikTok `sessionid`, Facebook `c_user`, Reddit `reddit_session`, non verificati dal vivo).

## Fatto il 2026-12-23 (Linux)
- `java.awt.FileDialog` su Linux restituisce ogni emoji come 4 caratteri e taglia 3 caratteri in fondo per ciascuna: nomi non ricostruibili. `NativeFileDialog.kt` usa `zenity` (ripiego: FileDialog se manca), con `GDK_DEBUG=no-portals` perché un portale rotto sembra un «Annulla» (uscita 1).
- Il `.deb` contiene questa correzione, il tag `v1.0.14` no (è nel commit successivo su `master`).
- I due test instabili di `ConvertStateTest` sono corretti (uno era un difetto vero: le impostazioni caricate tardi cambiavano il tipo di conversione).
- Convertitore: si scrive su `<nome>.alldown-part-<id>.<ext>` e si sposta sul file finale solo a conversione riuscita; `ConvertState` non cancella mai il file di uscita. Se l'app viene chiusa a forza può restare un `.alldown-part-`.
- Accesso rilevato da solo (`authDetected`): se il browser non si legge, l'analisi riprova una volta senza accesso, senza salvare la scelta.
- `assembleRelease` su Linux: il percorso della chiave in `keystore.properties` è sulla partizione di Windows; se non è montata la firma fallisce. Prove sul telefono senza chiave: `assembleDebug` con `applicationId` temporaneo `it.uvd.app.prova` in un worktree, così l'app vera e i suoi dati non si toccano.
- `adb shell find /sdcard` non segue il collegamento: usare `/sdcard/` con la barra finale. I parziali sono in `Android/data/<app>/files/downloads/`.
- Prove isolate: `nautilus --gapplication-service` si spegne da solo dopo poco, avviarlo subito prima di «Mostra nella cartella».

## Fatto il 2026-12-22 (Windows) — release `v1.0.14` pre-release
- Windows «Mostra nella cartella»: Explorer seleziona solo col testo esatto `/select,"<percorso>"`; Java riscrive gli argomenti con spazi, quindi `powershell -EncodedCommand` + .NET `Process.Start`, percorso nella variabile `UVD_SELECT`; ripiego: `explorer <cartella>`. Provato dall'utente e in automatico (file evidenziato da Convertitore e Cronologia).
- GIF: tavolozza calcolata sul video (`palettegen`/`paletteuse`, 10 fps, 128 colori, `Ffmpeg.kt`); stima `estimateConvertBytes` = peso sorgente × 2,7 × rapporto pixel, tetto 0,32 byte/pixel/fotogramma. Misure: PC 965 KB previsti / 738 KB veri; telefono 1,2 MB / 854 KB. Video sgranati: GIF fino a 2-3 volte più pesanti (scelta dell'utente).
- Linux: emoji nei nomi, vedi 2026-12-23 (la prima correzione non funzionava).
- `docs/guida-cookie.md`: guida per gli utenti.
- Android «Accedi a un sito…»: WebView in `LoginActivity.kt`, accesso salvato in `filesDir/site-login.txt` (`SITE_LOGIN_FILE`) solo se c'è il cookie di sessione; etichetta «Accesso fatto nell'app»; «Rimuovi» (`forgetCookies`) cancella anche i cookie della WebView; barra di caricamento; YouTube escluso (Google blocca gli accessi nelle app). Provato sul telefono in verticale e orizzontale (5 siti si aprono, Indietro, rotazione, «Fatto» senza accesso → avviso). Difetto lasciato: girando il telefono con l'elenco dei siti aperto, l'elenco si richiude.
- File di prova cancellati (nel Cestino); nessun lavoro in sospeso.

## Imparato il 2026-12-22
- Prove automatiche sul PC: funzionano dalla sessione principale dopo il permesso `Bash(powershell:*)` dato dall'utente (script in scratchpad con user32 per clic e foto della finestra; selezione di Explorer letta con `Shell.Application` COM). Un sotto-agente invece è stato bloccato lo stesso dal controllo di sicurezza: farle dalla sessione principale. Fare foto solo della finestra dell'app, non di tutto lo schermo (dati personali dell'utente).
- Percorsi con emoji negli appunti: passarli da un file UTF-8 (`Get-Content -Encoding UTF8`), non da stdin, altrimenti arrivano rovinati e l'app dice «Non riesco a leggere questo file» (falso allarme).
- `assembleRelease` aggiorna `kmp/androidApp/build/outputs/apk/release/`, non `dist/`: copiare e rinominare a mano. `packageMsi` esce in `kmp/desktopApp/build/compose/binaries/main/msi/`.
- Il telefono di prova perde spesso internet: `adb shell ping -c 1 8.8.8.8` prima delle prove con i siti.
- Il controllo `guard.sh` scambia `git worktree remove --force` per un push forzato se nello stesso comando c'è `git push`: lanciarli separati.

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
Prova dell'accesso vero sul telefono (utente).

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
