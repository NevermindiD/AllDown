# Handoff
Aggiornato: 2026-12-10 (sera, Linux) · Stato: 13.3 a metà: su Linux i 255 test desktop passano (anche `OwnerOnlyTest`) e il `.deb` è costruito (`dist/universal-video-downloader_1.0.0_amd64.deb`, copiato anche nella `dist/` della partizione Windows); manca l'installazione e la prova dell'utente (passi 5-6). Prima: fasi 9-15 fatte e in master (su GitHub); dati di login protetti meglio (copia privata dei cookie, link ripuliti, cartelle private su Linux). In attesa: 13.3 (pacchetto Linux `.deb`), 13.4 (pensione dell'app Python, solo con il sì dell'utente), prova della guida iPhone, prove a mano qui sotto.
## Next session
L'utente ha un dual boot. Prossima sessione su Windows: «continua dal file docs/handoff.md, sezione Windows». Su Linux: copia di lavoro `~/video-download`.
## Windows + Android — da fare nella prossima sessione su Windows
Prompt di avvio: «continua dal file docs/handoff.md, sezione Windows». Su Linux (2026-12-10) l'utente ha provato e approvato il `.deb`; poi sono entrati in master: tema scuro su Linux (`system/LinuxTheme.kt`, solo Linux), sottotitoli ripuliti (solo lingue di `SUB_LANG_NAMES` dai sottotitoli automatici: niente più «aa», «af»…), qualità del download come menu a tendina (`Select` in `ui/Components.kt`). Il codice è comune: Windows e Android li ricevono ricostruendo.
1. Nella copia Windows del progetto: le 171 modifiche segnate da `git status` sono solo fine riga/permessi (verificare con `git -c core.autocrlf=true -c core.fileMode=false diff --stat`), poi `git pull origin master`.
2. Da `kmp/`: `:shared:desktopTest`, poi `:desktopApp:packageMsi` (con `watch.sh --heavy`, `JAVA_HOME` come in «Good to know»); copiare il `.msi` in `dist/`. Android è già fatto: APK ricostruiti su Linux il 2026-12-10 23:45 (stessa chiave di firma, letta dalla partizione Windows), già in `dist/` e installati sul Mi A3 con `adb install -r`.
3. L'utente installa il `.msi` e prova: menu Qualità a tendina, Opzioni → Sottotitoli con nomi di lingue comuni.
4. Commit dei soli file nuovi in `dist/` non serve (`dist/` è ignorata); push solo se si cambia codice.

## Linux (13.3) — passi 1-4 fatti il 2026-12-10
Prova utente sul .deb: download ok. Tema: su Linux `isSystemInDarkTheme` di Compose è sempre falso, corretto con `system/LinuxTheme.kt` (legge `gsettings`, segue i cambi dal vivo) — da riprovare. Trascinare un file sul Convertitore «si blocca un attimo»: sessione GNOME Wayland, la finestra AWT gira via XWayland; il codice di drop non fa lavoro pesante nel thread UI. Probabile ritardo del ponte Wayland→XWayland, non corretto: chiedere all'utente se il file arriva comunque e quanto dura.
Su questo PC Linux: copia di lavoro in `~/video-download`; JDK 21 senza permessi di amministratore in `~/.local/share/jdk21-dl/jdk-21*` (usare `JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*) ./gradlew ...`); `fakeroot` e `dpkg-dev` già presenti. Passo 7 saltato: manca `python3.14-venv` (serve `sudo apt install python3.14-venv`, lo fa l'utente).
1. Codice aggiornato: `git clone` del repository `origin` (o `git pull origin master` se c'è già). Non lavorare sulla partizione Windows montata.
2. Serve un JDK 21 (pacchetto `openjdk-21-jdk`; per il `.deb` anche `fakeroot` e `dpkg-dev`). L'installazione con i permessi di amministratore la fa l'utente: dargli il comando completo da scrivere con `! ...`.
3. Da `kmp/`: `./gradlew --no-daemon --no-build-cache :shared:desktopTest`. Su Linux girano davvero i controlli dei permessi (`OwnerOnlyTest`: cartelle `rwx------`, file `rw-------`), mai verificati su Windows.
4. `./gradlew --no-daemon :desktopApp:packageDeb`, poi copiare il `.deb` da `kmp/desktopApp/build/compose/binaries/main/deb/` in `dist/`.
5. L'utente lo installa (comando `apt install ./dist/<nome>.deb` con permessi di amministratore) e apre l'app dal menu: deve partire senza errori. Controllare con `ls -ld` che la cartella dati dell'app e i suoi registri siano leggibili solo dall'utente.
6. Prova a mano dell'utente: Analizza + download di un video pubblico, poi Convertitore → MP3. Se qualcosa non va: correggere con il suo test, ramo breve, merge in master, `git push origin master`.
7. Python legacy, solo controllo: `python3 -m venv .venv-linux && .venv-linux/bin/pip install -r requirements-dev.txt && .venv-linux/bin/python -m pytest -q`.
Vincoli invariati: mai force-push, mai cookie/credenziali nei log, Analizza obbligatorio, l'agente non apre la GUI in primo piano (la apre l'utente dal menu).
## Next goals
1. Raccogliere l'esito delle prove a mano qui sotto e correggere ciò che non va.
2. 13.4: ritirare l'app Python (solo dopo il sì dell'utente e le prove di installazione).
3. 13.3: pacchetto Linux `.deb` su un PC Linux.
## Your turn
Prove a mano, una per riga. Dopo ognuna dimmi «ok» o cosa non va.
Windows (installatore `dist/Universal Video Downloader-1.0.0.msi`)
- [ ] Fai doppio clic sul `.msi`, completa l'installazione e apri il programma dal menu Start: deve aprirsi senza finestra nera e senza chiedere password di amministratore.
- [ ] Controlla che la finestra si apra in meno di 2 secondi (conta a occhio) e che al primo avvio prepari da solo il motore di download.
- [ ] Menu Aiuto > Informazioni: devono comparire la versione dell'app, di yt-dlp e di FFmpeg.
- [ ] Menu Strumenti > Aggiorna motore di download: deve comparire un messaggio nella pagina.
- [ ] Incolla un link di YouTube pubblico (premi Incolla con il link copiato), premi Invio per analizzare, scegli 1080p e scarica: il video deve finire nella cartella scelta.
- [ ] Scarica un video, stacca la rete a metà, poi premi Riprova in Cronologia: deve ripartire da dove si era fermato.
- [ ] Premi Sfoglia per scegliere la cartella di destinazione, il file `cookies.txt` e un file da convertire; prova anche a trascinare un file sul campo del convertitore.
- [ ] Chiudi la finestra mentre un download è in corso: deve chiederti «Annulla e chiudi» o «Resta».
- [ ] Forza un errore imprevisto (se non sai come, salta): deve comparire una finestra con il percorso del registro.
App Python precedente (solo se la usi ancora)
- [ ] Avvia il programma da `avvia.vbs` e da `avvia.bat` e chiudilo: l'avvio deve essere pulito e senza ripartenze.
- [ ] Con un video YouTube pubblico a 1080p controlla che il badge «JS» in alto indichi il runtime trovato.
Android (APK in `dist/`, istruzioni in `docs/android.md`; telefono Xiaomi Mi A3 collegato con adb)
- [ ] Installa l'APK giusto per il tuo telefono e aprilo.
- [ ] Da un'altra app usa Condividi > il nostro programma con un link: deve analizzare e poi scaricare, anche a schermo spento; il video finisce nella Galleria.
- [ ] Concedi il permesso per le notifiche (Android 13 o più recente) e controlla la notifica durante il download.
- [ ] Nella Cronologia prova Apri, Condividi e Riprova; controlla che l'anteprima del video si veda.
- [ ] Converti un file in mp3 dal Convertitore.
- [ ] Premi «Annulla tutto» durante due download: devono fermarsi entrambi.
- [ ] Accesso con account (Instagram/X): scegli il file `cookies.txt` e scarica un contenuto che lo richiede.
- [ ] Menu ⋮: «Aggiorna motore di download» e «Informazioni» (licenze) devono aprirsi.
- [ ] Attiva TalkBack e controlla che i pulsanti vengano letti con un nome chiaro; cambia il tema del telefono (chiaro/scuro) e controlla che l'app lo segua.
iPhone (guida `docs/iphone.md`)
- [ ] Se hai un iPhone: segui la guida passo per passo e dimmi dove ti blocchi (i passi segnati con * non sono mai stati provati).
Decisioni tue
- [ ] 13.4: dimmi se, dopo le prove, posso ritirare l'app Python.
## Good to know
- Analisi: `docs/refactor/full-app/analysis.md` (reperti F-NN, scelte, target, rete di sicurezza). Funzioni: `docs/features.md` (FE-NN). Scelte: `docs/decisioni.md`.
- Aspetto approvato: `docs/mockups/full-app/finale.html` + `tokens.md` (le direzioni A/B/C e `oggi.html` sono solo storia).
- Su questo PC (Windows) l'ambiente Python funzionante è `.venv` (CLAUDE.md va corretto nel task 9.1).
- Modifica non salvata dell'utente (Zoom in `url_manager.py` + testo del campo link): si conferma nel task 9.5.
- Nessun Mac: macOS solo preparato. iPhone: solo guida a-Shell (fase 15).
- Nessun profilo `.claude/pilot.md`: `/pilot` lo chiederà al primo avvio.
- Strumenti installati senza variabili d'ambiente globali (bloccate dai permessi): usare `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21 ./gradlew ...` dentro `kmp/`; Android SDK in `%LOCALAPPDATA%\Android\Sdk` (via `kmp/local.properties`), emulatore `uvd_phone`. Build pesanti sempre con `watch.sh --heavy`.
- Regole tecniche dagli spike: `docs/spike.md` e righe 2026-12-10 di `docs/decisioni.md`.
- `taskkill`/`Stop-Process` sono bloccati: chiudere l'emulatore con `adb emu kill`, Gradle con `--no-daemon`/`--stop`.
