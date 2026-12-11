# Handoff
Aggiornato: 2026-12-11 (Linux) · Stato: l'app si chiama **AllDown** ovunque (cartella dati interna invariata: `UniversalVideoDownloader`, di proposito). Linux: `.deb` 1.0.2 `alldown_1.0.2_amd64.deb` installato e provato dall'utente (avvio, download, «Mostra nella cartella», tema, trascinamento: ok); app Python legacy su Linux: 316 test verdi. `~/video-download` cestinata. `.msi` e `.apk` in `dist/` hanno ancora il vecchio nome.
## Next session
Prossima sessione **su Windows**, nella cartella del progetto (remote `origin` = AllDown). Prompt dell'utente: «continua dal file docs/handoff.md, sezione Windows».
Primo messaggio all'utente: la lista «Da fare» di `docs/da-fare.md` (regola in CLAUDE.md), poi i passi qui sotto.
## Windows — da fare nella prossima sessione
1. `git pull origin master` (da Linux la cartella sembrava piena di modifiche: erano solo fine riga e permessi visti da Linux; se `git status` su Windows mostra modifiche vere, chiedere prima di toccarle).
2. Da `kmp/`: `:desktopApp:packageMsi` e `:androidApp:assembleRelease` → in `dist/` con i nomi nuovi `AllDown-1.0.2.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`; togliere da `dist/` i file col vecchio nome (anche `universal-video-downloader_1.0.2_amd64.deb`). Il `.msi` ha lo stesso `upgradeUuid`: deve sostituire la vecchia installazione senza doppioni (da far verificare all'utente: una sola voce nel menu Start, cronologia presente).
3. Telefono: installare il nuovo `.apk` sopra il vecchio (stessa chiave di firma): nome «AllDown», cronologia presente; nuovi video nell'album «AllDown».
4. Poi le voci telefono di `docs/da-fare.md` (data in Galleria, «Tieni entrambi», tentativi) e la Release, solo se l'utente le sceglie.
Ogni correzione: test, ramo breve, merge in master, `git push origin master`. Mai force-push, mai dati personali nei file o nei commit.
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
