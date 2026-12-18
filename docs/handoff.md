# Handoff
Aggiornato: 2026-12-18 pomeriggio (Windows) · Stato: **AllDown 1.0.7** pubblicata e completa (release `v1.0.7`, «Latest»: `.msi`, `.deb`, due `.apk`). Il `.msi` e il `.deb` sono fatti dal codice prima del commit `fa2c99c`; gli `.apk` lo includono (solo telefono: «In lista» sotto Scarica, peso del file letto prima di spostarlo). Il telefono di prova ha una build identica numerata 1.0.8 (Android non torna indietro di numero senza disinstallare): si allinea con la prossima versione.

## Next session
1. `git pull origin master`.
2. Primo messaggio all'utente: la lista «Da fare» di `docs/da-fare.md` (regola in CLAUDE.md), poi si fa solo ciò che sceglie.
3. Prompt dell'utente: «continua dal file docs/handoff.md».

## Next goals (da `docs/da-fare.md`)
Proposta all'utente: i punti 1-5 insieme in un'unica versione **1.0.9** per PC e telefono (il telefono di prova ha già 1.0.8: il numero deve essere più alto).
1. Correzioni già su `master` (solo nei `.apk` della 1.0.7): «In lista: …» sotto Scarica, peso letto prima di spostare il file.
2. Selettore delle schede (Windows e Linux): il bordo azzurro del focus compare anche col mouse (`focusRing` in `AppShell.kt` `NavItem`): mostrarlo solo con la tastiera, per tutti gli usi di `focusRing`. Screenshot dell'utente visto il 2026-12-18.
3. PC: finestra di sistema per scegliere i file (`java.awt.FileDialog`; cartelle restano `JFileChooser`).
4. «Proponi il link copiato»: nome nuovo (es. «Incolla da solo i link copiati»), attivabile prima del primo link, incolla da solo.
5. PC: secondo clic sull'icona con AllDown già aperto → portare davanti la finestra aperta invece dell'avviso «già aperto» (`SingleInstance` + `Main.kt`).
6. iPhone: `docs/iphone.md` su un iPhone vero.

## Nuova versione
Flusso usato per la 1.0.7: da Linux si crea la release con il `.deb` come «pre-release» (`docs/linux-release.md`), poi da Windows si aggiungono `.msi` e `.apk` e la si segna «Latest» (`docs/windows-release.md`). Alzare `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt`, sempre tre numeri X.Y.Z (l'`.msi` legge solo tre numeri; da lì prendono il numero anche `.deb` e `.apk`) (con lo stesso numero l'`.msi` rifiuta di aggiornare quello installato), rifare `.msi` e `.apk` da Windows e `.deb` da Linux. Nomi in `dist/`: `AllDown-X.Y.Z.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`, `alldown_X.Y.Z_amd64.deb`; poi `gh release create vX.Y.Z` con i quattro file.

## Your turn
Niente in sospeso: alla prossima sessione scegli dall'elenco «Da fare».

## Good to know
- Stime del peso: download da `parseFormats` (filesize, altrimenti tbr × durata; video-only + audio; reel Instagram: dimensione chiesta al server) ed `estimateDownloadBytes` in `core/Options.kt`; convertitore `estimateConvertBytes` in `ConvertState.kt` (video: pixel × 30 fps × bit per pixel della qualità, mai oltre il bitrate della sorgente; audio: bitrate × durata). Tempo previsto: velocità imparate dai download e conversioni reali, salvate nelle impostazioni (`speed_*`).
- Peso sul telefono: `MediaStore`/`OpenableColumns.SIZE` di un file appena pubblicato può essere vuoto o vecchio (la Galleria diceva 447 KB per un MP3 da 646 KB): il peso si legge dal file locale prima di `publish`.
- Prove sul telefono: ogni passo in verticale E orizzontale, il resoconto dice OK/KO per entrambe (regola dell'utente). Un agente via `adb` non riesce a scegliere più file nel selettore di sistema: quella prova la fa l'utente a mano.
- Il selettore file di sistema sul Mi A3 (`documentsui`) va spesso in crash da solo: non è AllDown. Scelta multipla: tenere premuto il primo file.
- Scelta dei file sul PC: oggi `JFileChooser` (finestra di Java); l'utente vuole quella del sistema (voce in «Da fare»). Le cartelle restano `JFileChooser`.
- Windows: `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21 ./gradlew ...` dentro `kmp/`; Android SDK in `%LOCALAPPDATA%\Android\Sdk`; build pesanti con `~/.claude/scripts/watch.sh --heavy`.
- Linux: copia di lavoro `~/AllDown`; `JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*)`; `fakeroot` e `dpkg-dev` presenti.
- Telefono di prova: Xiaomi Mi A3 (Android 11) via `adb`; app `it.uvd.app`; video in `Movies/AllDown`. Le prove cancellano solo i file che creano.
- Commit con l'email anonima di GitHub già impostata nella cartella; mai email personale, nome utente del PC o seriali nei file.
- Cartella dati interna ancora `UniversalVideoDownloader`, di proposito (chi aggiorna non perde la cronologia).
- Su Windows resta la cartella `.venv` (~800 MB) della vecchia app Python: si cancella solo su richiesta dell'utente.
- `taskkill`/`Stop-Process` sono bloccati: Gradle con `--no-daemon`.
- Scelte approvate: `docs/decisioni.md`; regole tecniche: `docs/spike.md`; aspetto: `docs/mockups/full-app/finale.html`.
