# Piano di correzione — Universal Video Downloader

Fonte dei problemi: `docs/ANALISI.md` (i codici tra parentesi, es. `[D1]`, rimandano lì).
Specifica originale: `docs/specifica.md`. Piano del rifacimento (fasi 9-15): analisi in `docs/refactor/full-app/analysis.md`, scelte in `docs/decisioni.md`, aspetto approvato in `docs/mockups/full-app/finale.html` + `tokens.md`.

Legenda: `[ ]` da fare · `[~]` codice fatto e verificato dai test, manca una prova a mano dell'utente · `[x]` fatto.
Un task = un commit. Dopo ogni task: `.venv-linux/bin/python -m pytest -q` verde.

Ordine delle fasi: prima le fondamenta (si può verificare), poi i bug che danno **risultati sbagliati**
o **perdono dati**, poi portabilità, poi architettura, infine funzioni mancanti e distribuzione.

---

## Fase 0 — Fondamenta (repo, ambiente Linux, test isolati)

Definition of Done: repo git con primo commit; `.venv-linux` funzionante; `pytest` verde senza
toccare `logs/history.db` né `downloads/` del progetto.

- [x] 0.1 Repo git: `git init`, `.gitignore` aggiornato (aggiungere `.venv-linux/`, `.claude/obiettivi/`, `.claude/settings.local.json`, `comando chat.txt`, `*.log`, `quarantine/`), commit iniziale `chore: stato di partenza`. [R1]
- [x] 0.2 Documentazione di lavoro: spostare `note.txt` → `docs/specifica.md` (`git mv`, contenuto invariato). Verificare che `CLAUDE.md` esista e sia coerente con i comandi reali. [R5]
- [x] 0.3 Dipendenze: `requirements.txt` solo per l'esecuzione (`yt-dlp`, `PySide6`, `imageio-ffmpeg`); nuovo `requirements-dev.txt` (`-r requirements.txt` + `pytest`; niente `pytest-qt`, non è approvato). Creare `.venv-linux` (`python3 -m venv .venv-linux && .venv-linux/bin/pip install -r requirements-dev.txt`). Aggiornare `avvia.bat` per usare `requirements.txt` e fermarsi con un messaggio se `pip` fallisce (rimuovere il venv a metà). Nuovo `avvia.sh` per Linux. Il `.venv/` Windows esistente **non va toccato**. [P2, R3]
- [x] 0.4 `tests/conftest.py`: `os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")` in cima, fixture unica `qapp` (session), fixture `tmp_paths` che reindirizza cartella dati/cronologia/download in `tmp_path` (per ora con `monkeypatch` sulle funzioni che calcolano i percorsi; diventa pulita col task 3.1). Togliere le fixture duplicate. Test: dopo la suite `logs/history.db` ha la stessa data di modifica di prima. [T2, T3]

## Fase 1 — Download: risultati corretti

Definition of Done: chi sceglie un formato video riceve un video della qualità scelta; chi sceglie audio
riceve l'audio; nessun download "silenziosamente diverso"; test con yt-dlp finto per tutto.

- [x] 1.1 Test di regressione prima della correzione: `tests/test_video_analyzer.py` con `raw_formats` di esempio (copiare quelli dello script di verifica in `docs/ANALISI.md` D1/D2: 139/140 m4a, 136 avc1 720p, 398 av01 720p, un muxed 18). Devono fallire sui punti D1 e D2. [T1]
- [x] 1.2 Modello esplicito della scelta: aggiungere a `VideoFormat` un campo `kind: Literal["auto_best", "audio_extract", "video", "audio", "muxed"]` impostato da `VideoAnalyzer`; `DownloadManager.download()` riceve il `VideoFormat` (o `format_id` + `kind`) e decide l'estrazione audio **solo** con `kind == "audio_extract"`. Eliminare il test sulle sottostringhe del `format_id`. [D1]
- [x] 1.3 Deduplica: per ogni chiave tenere il formato **migliore** (tbr più alto, a parità `filesize` più grande); chiave = `(height, fps>30, is_muxed, kind)` per il video, `(ext)` per l'audio. Mostrare il codec nell'etichetta quando due voci hanno la stessa altezza (es. `720p · AV1`). [D2]
- [x] 1.4 Selettori senza sorprese: video-solo → `"<id>+bestaudio[ext=m4a]/<id>+bestaudio"` (niente `/best` finale); "Migliore qualità" → `bv*+ba/b` con `format_sort` `["res", "vcodec:h264", "acodec:aac"]` quando l'uscita è mp4, così il file si apre ovunque. Documentare la scelta nel docstring. [D3]
- [x] 1.5 FFmpeg mancante: `VideoAnalyzer` riceve `ffmpeg_available`; senza FFmpeg le voci che richiedono unione/conversione sono escluse oppure etichettate `[serve FFmpeg]` e non selezionabili; "Solo audio" diventa "Solo audio (formato originale)". Test per entrambi i casi. [D4]
- [x] 1.6 Playlist, dirette, DRM: in `analyze()` se `info["_type"] == "playlist"` → `VideoAnalyzerError("È una playlist: incolla il link di un singolo video")`; se `is_live` → errore chiaro; escludere i formati con `has_drm`; se restano solo formati DRM → errore DRM. Test con dizionari finti (monkeypatch di `YoutubeDL.extract_info`). [D5]
- [x] 1.7 Percorso finale reale: leggere `info["requested_downloads"][-1]["filepath"]` (ripiego su `prepare_filename` solo se manca) dopo i post-processori. Togliere l'ipotesi `.mp3`. Test con `extract_info` finto che restituisce `requested_downloads`. [D6]
- [x] 1.8 Annullamento: eccezione derivata da `yt_dlp.utils.DownloadCancelled`; aggiungere `postprocessor_hooks` che controllano lo stesso flag; il flag si azzera **prima** di creare il worker, non dentro `download()`. Test: hook che annulla al primo richiamo → stato `cancelled` in cronologia, nessun file rimasto, nessun messaggio d'errore. [D8, D9]
- [x] 1.9 Pulizia completa: registrare **tutti** i nomi visti dagli hook (`filename`, `tmpfilename`, `info_dict["__files_to_merge"]` se presente) e alla pulizia rimuovere quei file più `*.part`, `*.ytdl`, `*.part-Frag*` con lo stesso prefisso, solo dentro la cartella di destinazione. Test con file finti in `tmp_path`. [D7]
- [x] 1.10 Spazio su disco: minimo = max(100 MB, 1,2 × dimensione stimata del formato) se nota. Test con `shutil.disk_usage` finto. [D10]
- [x] 1.11 Avvisi e log di yt-dlp: passare `logger` (adattatore verso `logging`) al posto di `quiet`/`no_warnings`, così gli avvisi finiscono nel file di log (task 3.4). Messaggi d'errore senza doppio prefisso. [D11, D15]
- [x] 1.12 Avanzamento: indicare il flusso (`Video 1/2`, `Audio 2/2`) nel messaggio, "Finalizzazione…" solo dopo l'ultimo flusso (o da `postprocessor_hooks`), totale ignoto → `percent = -1` e barra indeterminata nella UI; inviare al massimo ~10 aggiornamenti al secondo. [D12]
- [~] 1.13 Runtime JavaScript per YouTube: rilevare `deno`/`node`/`bun` con `shutil.which` e passare `js_runtimes` a yt-dlp (entrambi analyzer e download); badge in alto come per FFmpeg ("JS: node"). Se nessuno: avviso non bloccante. Prova reale in «Tocca a te» (un video YouTube pubblico, 1080p). [D13]
- [x] 1.14 Nome piattaforma coerente: `platform` = `URLManager.detect_platform()` se riconosciuta, altrimenti `extractor_key`. [D14]

## Fase 2 — Convertitore e media processor

Definition of Done: nessuna conversione può bloccarsi; nessun file sovrascritto senza conferma; la UI non
si congela mai selezionando un file.

- [x] 2.1 Stallo stderr: `-nostats -loglevel error` nel comando, stderr letto da un thread (o in un file temporaneo) e ultime righe usate per il messaggio d'errore. Test: conversione di un file di prova di 60 s con `-loglevel info` forzato non si blocca (timeout del test 60 s). [M1]
- [x] 2.2 Codifica: tutte le chiamate `subprocess` con `encoding="utf-8", errors="replace"`; un unico helper `run_silent()`/`popen_silent()` in `src/core/proc.py` con i flag "senza finestra" per Windows (sostituisce le 3 copie e il monkey-patch globale di yt-dlp, se yt-dlp lo permette; altrimenti tenerlo ma isolato e documentato in un solo punto). Test con un file dal nome `prova àèì 日本 🎵.mp4`. [P6, P5, M5]
- [x] 2.3 Lettura metadati veloce: `get_media_info`/`get_media_duration` usano `ffmpeg -hide_banner -i file` (solo intestazione, nessuna decodifica) con timeout 5 s. Test: durata e stream corretti sul file di prova. [M2]
- [x] 2.4 Metadati fuori dal thread UI: `ConverterWidget` analizza il file in un `ProbeWorker` (QThread) e solo quando il percorso è stabile (fine digitazione: `editingFinished`, drop, sfoglia), ignorando risultati di un percorso non più attuale. Test widget: `load_file` non chiama ffmpeg nel thread principale (monkeypatch che verifica il thread). [M2]
- [x] 2.5 File esistente: se l'uscita esiste, dialogo "Sostituisci / Rinomina (aggiunge `(1)`, `(2)`…) / Annulla"; `-y` solo dopo "Sostituisci". Logica del nome libero come funzione pura testata. [M3, F2]
- [x] 2.6 Opzioni coerenti: mostrare solo le opzioni che il comando usa davvero (bitrate per OGG via `-b:a`, WebM con CRF da `video_quality` e bitrate audio); togliere `wma`/`opus` dal set o offrirli davvero; disabilitare "audio" se il file non ha audio e "video" se non ha video (dai metadati). Test della costruzione del comando come funzione pura `build_ffmpeg_args()`. [M4]
- [x] 2.7 Pulizia codice morto: rimuovere `merge_media` (o coprirlo con un test se si decide di tenerlo), `video_quality_row_widget`, il commento sbagliato M6; helper unici `format_size()`/`format_duration()` in `src/utils/formatting.py` usati da modelli, processor e cronologia. [M5, M6]

## Fase 3 — Portabilità e architettura di base

Definition of Done: l'app parte e funziona su Linux (Apri/Cartella inclusi); cartelle dati per utente;
un solo `HistoryManager`; log su file.

- [x] 3.1 `src/config.py` unico: `data_dir()` (QStandardPaths AppDataLocation), `default_download_dir()` (MoviesLocation/`Universal Video Downloader`), `log_dir()`, `quarantine_dir()`; variabile d'ambiente `UVD_DATA_DIR` per i test. Sostituire i 5 calcoli da `__file__`. Migrazione: se esiste il vecchio `logs/history.db` del progetto e il nuovo no, copiarlo una volta. Aggiornare `conftest.py` per usare `UVD_DATA_DIR`. [P3, T2]
- [x] 3.2 Aprire file e cartelle: helper `open_path(path)` / `reveal_in_folder(path)` con `QDesktopServices.openUrl(QUrl.fromLocalFile())`; sostituire i 6 `os.startfile`. Test: helper chiamato con monkeypatch di `QDesktopServices.openUrl`. [P1]
- [x] 3.3 Iniezione delle dipendenze: `MainWindow` crea un solo `HistoryManager` e lo passa a `DownloadWidget` → `DownloadWorker` → `DownloadManager`; nessun `HistoryManager()` implicito nei costruttori (parametro obbligatorio). [U5]
- [x] 3.4 Logging: `src/logging_setup.py` con `RotatingFileHandler` in `log_dir()` (1 MB × 3), `sys.excepthook` e `threading.excepthook` che loggano e mostrano un dialogo "Errore imprevisto" con il percorso del log. Mai cookie o percorsi dei cookie nei log. [U7]
- [x] 3.5 Testi e controlli dipendenti dalla piattaforma: Defender solo con `os.name == "nt"`; font di sistema (niente "Segoe UI" fisso: `QApplication.font()`); `bin/ffmpeg(.exe)` secondo la piattaforma; banner sicurezza con testo onesto (task 4.4). [P4]
- [x] 3.6 `translate_error` in `src/core/errors.py` (con test per i casi principali: privato, età, 403, 404, 429, timeout, DRM, spazio). [U8, T4]

## Fase 4 — Sicurezza proporzionata

Definition of Done: nessun download legittimo viene cancellato; ciò che è sospetto va in quarantina,
non eliminato; i testi non promettono ciò che il programma non fa.

- [x] 4.1 Quarantena invece di cancellazione: `_safe_quarantine_or_delete` sposta in `quarantine_dir()` con nome `<timestamp>_<nome>.quarantined` (non eseguibile) e registra in cronologia lo stato `blocked` con il motivo. Test: file sospetto spostato, non perso. [S1]
- [x] 4.2 Controlli utili e veloci: tenere lista bianca (ampliata a `.m4v .3gp .flv .ts .aac .m4b`) e controllo intestazione (MZ/ELF/script in testa); accettare MPEG-TS (`0x47`) per `.mp4`/`.ts`; togliere il controllo "doppia estensione" (il nome lo genera il nostro modello) oppure applicarlo solo all'estensione finale; togliere la scansione di stringhe su tutto il file (falsi positivi) — decisione da annotare. Test: i file generati da FFmpeg per ogni estensione della lista passano; MZ camuffato bloccato. [S1, S2]
- [x] 4.3 Validazione FFmpeg leggera: `ffmpeg -v error -i file -t 2 -f null -` (solo i primi secondi) con timeout 10 s; timeout = avviso nel log, non salto silenzioso. [S3]
- [x] 4.4 Testi onesti: banner "Controlli sul file scaricato: tipo di file, intestazione, leggibilità" (+ "Microsoft Defender" solo se trovato); messaggio di fine "Download completato e controllato". README allineato. [S4]
- [x] 4.5 URL: risolvere il nome (`socket.getaddrinfo`, timeout 3 s) e rifiutare se **tutti** gli IP sono privati/loopback/link-local; rifiutare host numerici non standard (decimale/ottale/esadecimale). Documentare che i redirect non sono controllati (rischio accettato per app desktop). Test con `getaddrinfo` finto. [S5]
- [x] 4.6 Miniature: solo `http(s)`, timeout 10 s (`QNetworkRequest.setTransferTimeout`), massimo 5 MB letti. [S6]

## Fase 5 — Stato dell'interfaccia e thread

Definition of Done: nessuna combinazione di clic durante analisi/download porta a stati incoerenti;
chiudere la finestra è sempre sicuro.

- [x] 5.1 Segnali dei worker rinominati (`succeeded`, `failed`, `cancelled`, `progress`); `QThread.finished` nativo collegato a `deleteLater`; i worker non vengono distrutti mentre girano (riferimento tenuto fino a `finished`). [U4]
- [x] 5.2 `closeEvent`: se c'è un download/conversione attivo chiedere conferma ("Annulla e chiudi" / "Resta"); su conferma annullare, attendere il thread (max 10 s con barra d'attesa), marcare la cronologia `cancelled`. Test: `closeEvent` con worker finto in corsa. [U1]
- [x] 5.3 Macchina a stati del pannello download (`IDLE`, `ANALYZING`, `READY`, `DOWNLOADING`) in un metodo unico `_apply_state()` che abilita/disabilita **tutti** i controlli (URL e Incolla bloccati durante analisi e download). Confronto URL per uguaglianza esatta (dopo `strip`). Risultato d'analisi scartato se l'URL nel frattempo è cambiato (token di richiesta). Test per ogni transizione. [U2]
- [x] 5.4 Miniature: azzerare all'avvio dell'analisi, ignorare risposte di richieste vecchie (token), annullare la richiesta precedente. [U3]
- [x] 5.5 Preferenze: tabella `settings` (chiave/valore) nel DB o `QSettings`; salvare cartella di destinazione, cartella del convertitore, browser per i cookie, modalità/formato del convertitore; ripristinarle all'avvio. Test di andata e ritorno. [U6]

## Fase 6 — Cronologia

Definition of Done: la cronologia rappresenta sempre lo stato reale e offre le azioni previste dalla specifica.

- [x] 6.1 Versione di schema: `PRAGMA user_version` + migrazioni in ordine; migrazione 1 aggiunge `kind TEXT NOT NULL DEFAULT 'download'` e `source_path TEXT`, indice su `created_at`. Le conversioni scrivono `kind='conversion'` e il percorso sorgente in `source_path` (non in `url`). Test: DB della versione attuale (creato con lo schema vecchio) migrato senza perdita. [H2]
- [x] 6.2 Righe orfane: all'avvio le righe `in_progress` diventano `interrupted` ("Interrotto: chiusura del programma"). Test. [H1]
- [x] 6.3 Azioni: "Riprova" per `failed`/`cancelled`/`interrupted` (riempie l'URL nella scheda Scarica e avvia l'analisi), "Converti" per i completati (usa `open_converter_with_file`). Paginazione o limite configurabile. [H3]
- [x] 6.4 DB corrotto: in apertura, se `sqlite3.DatabaseError` → rinominare in `history.db.corrupt-<data>`, crearne uno nuovo, avvisare l'utente. Test con file spazzatura. [H4]

## Fase 7 — Funzioni della specifica mancanti

Definition of Done: coda funzionante con limite, aggiornamento del motore dall'interfaccia.

- [x] 7.1 Coda di download: `DownloadQueue` (logica pura, testata) con limite di download simultanei (predefinito 2, nelle preferenze); nella scheda Scarica "Aggiungi alla coda" accanto a "Avvia download"; elenco della coda con stato e "Annulla" per elemento. [F1]
- [x] 7.2 File già esistente nei download: prima di scaricare, se il file finale previsto esiste → stesso dialogo del 2.5 (Sostituisci → `overwrites: True`; Rinomina → suffisso nel modello di nome). [F2]
- [x] 7.3 Ripresa: non cancellare i `.part` sugli **errori di rete** (solo su annullamento); "Riprova" riprende con `continuedl`. [F4]
- [x] 7.4 Aggiornamento di yt-dlp: voce di menu "Aggiorna motore di download" che esegue `python -m pip install -U yt-dlp` nel venv in un worker, mostra la versione prima/dopo e chiede il riavvio; disabilitata quando l'app è congelata (PyInstaller) con il messaggio "scarica la nuova versione". Versione di yt-dlp mostrata nella barra di stato. [F3, R3]

## Fase 8 — Test, documentazione, distribuzione

Definition of Done: suite completa verde; README e LICENSES veri; eseguibile Windows costruibile.

- [x] 8.1 Test mancanti: `DownloadManager` con `YoutubeDL` finto (successo, errore di rete, annullamento, SecurityAlert → quarantena), cartelle con spazi e caratteri accentati, `translate_error`. Copertura dei moduli `src/core` ≥ 80 % se `pytest-cov` è approvato, altrimenti elenco dei casi in questo file. [T1, T4]
  Casi coperti (pytest-cov non è approvato, quindi niente percentuale; elenco per modulo di `src/core`):
  - `download_manager`: successo con cronologia, tipo di formato (video/audio/auto), annullamento prima e durante, pulizia completa, errore di rete con file conservati, errore permanente con pulizia, blocco di sicurezza con quarantena reale, spazio su disco, percorso finale, avanzamento a più flussi, cartelle con spazi e accenti.
  - `video_analyzer`: deduplica, selettori, senza FFmpeg, playlist/dirette/DRM, nome piattaforma.
  - `security_guard`: ogni estensione della lista bianca generata con FFmpeg, MPEG-TS, ELF/MZ, firma, troncamento, timeout registrato, quarantena senza sovrascritture.
  - `media_processor` / `proc`: sonda dell'intestazione, stallo di stderr, nomi Unicode, argomenti FFmpeg per ogni formato.
  - `url_manager`: forme IP nascoste, DNS privato/pubblico/lento, `errors`: messaggi e riconoscimento errori di rete.
  - `download_queue`, `updater`, `js_runtime`: logica pura e casi limite.
- [x] 8.2 README: struttura reale, Linux + Windows, comandi `avvia.sh`/`avvia.bat`, test, limiti (DRM, siti non supportati, runtime JS), sicurezza descritta con onestà. [R2]
- [x] 8.3 LICENSES: aggiungere imageio-ffmpeg (BSD-2), nota che il binario FFmpeg incluso è una build GPL (obblighi se si distribuisce l'eseguibile), nota LGPL di PySide6 con PyInstaller (preferire `--onedir`). [R4]
- [-] (SUPERATO dal rifacimento in Kotlin, fase 13: l'app Python non verrà distribuita) 8.4 Distribuzione: `packaging/uvd.spec` per PyInstaller `--onedir` (include il binario di imageio-ffmpeg), script `scripts/build_windows.bat`. PyInstaller **da approvare** (pacchetto nuovo). Prova di build e avvio su Windows in «Tocca a te». [R4]
- [x] 8.5 Pulizia del repository: rimuovere `__pycache__/` tracciati, normalizzare i permessi (`chmod 644` sui file, `755` sugli script), `comando chat.txt` lasciato fuori da git (non cancellarlo). [R5]

---

# Rifacimento full-app (2026-12-10)
Obiettivo: un'unica app Kotlin Multiplatform per PC (Windows, Linux, macOS) e Android, con l'aspetto approvato; l'app Python resta in uso, messa in sicurezza, fino alla parità. Reperti `F-NN` in `docs/refactor/full-app/analysis.md`; funzioni `FE-NN` in `docs/features.md`.
Su questo PC (Windows) i test Python si lanciano con `.venv/Scripts/python -m pytest -q; echo exit=$?`.

## Fase 9 — Messa in sicurezza dell'app attuale (Python)
Definition of Done: la cronologia non può più sparire per un aggiornamento interrotto o un database bloccato; nessuna password dei link in chiaro; avvio Windows pulito. Test: `.venv/Scripts/python -m pytest -q; echo exit=$?` verde con exit 0.
- [x] 9.1 Documenti allineati a Windows: comandi di `CLAUDE.md` per Windows (`.venv\Scripts\python.exe`), Linux secondario; togliere la frase "ambiente di un altro PC" anche da `ANALISI.md` P2; riferimenti a `note.txt` → `docs/specifica.md`. [F-421, F-422]
- [x] 9.2 Migrazioni sicure: ogni migrazione in `BEGIN…COMMIT` insieme a `user_version`; "database corrotto" solo se `PRAGMA quick_check` fallisce (bloccato/sola lettura → messaggio, nessuno spostamento, nessun crash per `PermissionError`); `journal_mode=WAL` e `timeout=15`; conversione salvata in un solo INSERT; vecchio `logs/history.db` rinominato `.migrated` dopo la copia. Test: migrazione interrotta a metà, DB bloccato, legacy non ricopiato. [F-301, F-302, F-115, F-313, F-314]
- [x] 9.3 Link senza segreti: `redact_url()` in `src/utils/` (parametri `pwd`, `password`, `token`, `sig`, `signature`, `key`, `auth`, `access_token` → `***`) usata prima di salvare in cronologia, nel tooltip, in `RedactFilter` dei log e in `translate_error`. Test sui tre punti. [F-304, F-305]
- [~] 9.4 Avvio Windows: `exit /b 0` dopo la `pause` finale di `avvia.bat`; `avvia.vbs` ripiega su `avvia.bat` (finestra visibile) se il Python del venv non parte. Prova a mano in «Tocca a te». [F-413, F-412]
- [x] 9.5 Zoom: confermare la modifica non salvata dell'utente con il confronto sul nome host (`zoom.us` o sottodominio) e test positivo/negativo. [F-107, F-108]
- [x] 9.6 Una sola istanza: `QLockFile` nella cartella dati; la seconda istanza mostra "Il programma è già aperto" ed esce senza toccare la cronologia. Test con due lock. [F-303, F-414]

## Fase 10 — Prove dei punti rischiosi (spike) e strumenti
Definition of Done: `docs/spike.md` con, per ogni prova, comando eseguito, output osservato e versione dello strumento. Nessun codice di prodotto.
Richiede: pacchetti approvati (sezione sotto) e strumenti installati su questo PC (JDK 17+, Android SDK command-line tools; Gradle tramite wrapper).
- [x] 10.1 Progetto vuoto `kmp/` (moduli `shared`, `desktopApp`, `androidApp`) che apre una finestra su Windows e produce un APK debug. Comandi: `./gradlew :desktopApp:run`, `./gradlew :androidApp:assembleDebug`.
- [x] 10.2 Desktop: `yt-dlp.exe` ufficiale lanciato dall'app: `-J` (formati), `--newline --progress-template` (avanzamento), annullamento con pulizia dei parziali, `-U` (aggiornamento) dentro la cartella dati; FFmpeg statico (gyan.dev) per unione e conversione; rilevamento del browser predefinito su Windows (registro `UrlAssociations\http\UserChoice`) e Linux (`xdg-settings get default-web-browser`) e `--cookies-from-browser`.
- [x] 10.3 Android (prima su emulatore Android sul PC; telefono reale dell'utente collegato più avanti, prova in «Tocca a te»): youtubedl-android 0.18.x: analisi, download con unione audio/video, conversione di un file qualsiasi con l'FFmpeg incluso, aggiornamento di yt-dlp; come accedere a Instagram/X (file cookies.txt o schermata web interna): scelta registrata in `docs/decisioni.md`.
- [x] 10.4 Room 3 KMP su desktop e Android con lo stesso schema; lettura in sola lettura di un `history.db` Python.

## Fase 11 — Nuova app PC: fondamenta
Definition of Done: l'app Kotlin si apre su Windows con barra laterale, tema chiaro/scuro dal sistema e le tre schermate vuote come `finale.html`; logica portata con i suoi test verdi (`./gradlew :shared:allTests`).
Visual spec: `docs/mockups/full-app/finale.html`, `tokens.md` (D: mockup finale).
- [x] 11.1 Tema da `tokens.md` (colori chiaro/scuro, testo, spazi, raggi, altezze), icone SVG monocromatiche, test dei contrasti dai token.
- [x] 11.2 Navigazione (barra laterale desktop / barra in basso Android) e schermate vuote con stati vuoti e testo guida. [F-216]
- [x] 11.3 Porting della logica in `commonMain` con i test: scelta e deduplica dei formati, selettori, DRM/playlist/dirette, nomi file e `title_budget`, argomenti FFmpeg, traduzione errori con rimedio (+ "Mostra dettagli"), `redactUrl`, coda con limite di simultanei. [F-29]
- [x] 11.4 Database Room: cronologia (con `format_id`, `kind`), impostazioni; migrazioni testate.

## Fase 12 — Nuova app PC: tutte le funzioni (parità)
Definition of Done: ogni riga di `docs/features.md` ha in colonna "Kotlin" un test o una prova a mano superata; cambi approvati applicati.
- [x] 12.1 (prima: ritocchi rimasti da 11.2 — bordo della barra laterale solo a destra; su telefono il campo link su una riga intera sopra Incolla/Analizza; misure touch 48 dp solo su Android, non per larghezza; togliere `room.runtime` inutilizzato da androidApp) Scarica: link, Incolla, Analizza, qualità, cartella, "Scarica" che mette sempre in lista; lista con avanzamento, Annulla, Apri, Rimuovi, Svuota; errori scritti nella riga; nessun popup a fine download. [F-201, F-205, F-206]
- [x] 12.2 Accesso con account: browser predefinito rilevato e ricordato, elenco Chrome, Edge, Firefox, Brave, Opera, Vivaldi, Safari, Chromium; file cookies.txt; sezione chiusa con una riga di spiegazione. [F-202, F-204]
- [x] 12.3 Cronologia: ricerca per titolo o sito, Apri, Mostra nella cartella, Riprova con la stessa qualità, Rimuovi (con conferma), Svuota; aggiornamento automatico. [F-210, F-211, F-209]
- [x] 12.4 Convertitore: scelta file (anche trascinando), Video/Audio, formato e qualità coerenti con il file, file esistente → Sostituisci/Tieni entrambi, avanzamento e Annulla, avviso chiaro se FFmpeg manca, conversioni (anche fallite) in cronologia. [F-207, F-208]
- [x] 12.5 Sicurezza e sistema: controllo spazio su disco, controllo del file scaricato e quarantena con "Apri quarantena", una sola istanza, avviso a fine download se la finestra è ridotta, icona e nome corretti nella barra di Windows, "Aggiorna motore di download", "Apri cartella dati". [F-308, F-309, F-417, F-418]
- [x] 12.6 Accessibilità: focus visibile, nome accessibile su ogni pulsante con icona, scorciatoie (Ctrl+1/2/3, Ctrl+V nel campo link), bersagli ≥ 32 px, stato mai solo a colori. [F-13…F-18]
- [x] 12.7 Lacune di parità (colonna "Kotlin" di `docs/features.md`) e correzioni della revisione di fine fase: conferma alla chiusura con operazioni in corso (FE-06), avviso all'avvio e recupero per un database illeggibile spostato e ricreato (FE-07, FE-64), miniatura del video (FE-22), "Mostra nella cartella" in Scarica (FE-26), riga sui controlli di sicurezza (FE-31), scelta dei download simultanei (FE-38), Invio avvia la conversione (FE-54), test di "Mostra altri" (FE-57), "Converti" dalla cronologia (FE-61).

- [x] 12.8 Analizza come controllo di sicurezza (D: ruolo di «Analizza»), tutto in locale: sito non riconosciuto (estrattore `generic` di yt-dlp) → avviso giallo «Sito non riconosciuto: controlla di fidarti prima di scaricare» e conferma esplicita; link diretti a file non video (.exe .msi .scr .bat .cmd .apk .jar .zip .rar .7z .js .lnk .iso…) → rifiuto; abbreviatori noti (bit.ly, t.co, tinyurl…) → mostrare «Il link porta a: <dominio>» (dal campo `webpage_url` dell'analisi, nessuna richiesta in più); domini ingannevoli (punycode `xn--`, alfabeti misti, nomi tipo `youtube.com.altro.xyz`) → avviso; `http://` senza protezione → avviso; dopo il download, formato annunciato ≠ contenuto reale (ffprobe senza flussi audio/video) → quarantena. «Riprova» dalla cronologia ripete gli stessi controlli (analisi leggera) prima di scaricare. Riquadro «Controlli di sicurezza» nel risultato dell'analisi con l'esito di ogni controllo in parole semplici. Test per ogni controllo.
- [x] 12.9 Funzioni aggiunte (ricerca su Seal, YTDLnis, Parabolic, ytDownloader, 4K — 2026-12-10): sottotitoli incorporati con scelta della lingua (`--embed-subs --sub-langs`, italiano preselezionato se c'è); copertina e informazioni nel file (`--embed-thumbnail --embed-metadata`, attivo di default); solo audio in MP3/M4A/Opus/FLAC (`-x --audio-format`); scaricare solo un pezzo (da–a, `--download-sections`); limite di velocità facoltativo (`-r`); playlist: invece del rifiuto, elenco dei video con caselle da spuntare (massimo 50 per volta, `--playlist-items`), ognuno passa dalla lista dei download; proposta del link copiato negli appunti all'apertura della finestra (disattivata di default, attivabile). Opzioni raggruppate in un riquadro «Opzioni» chiuso sotto la scelta della qualità, ricordate tra un avvio e l'altro.

## Fase 13 — Passaggio alla nuova app su PC
Definition of Done: su questo PC la nuova app installata contiene la cronologia e le impostazioni di quella Python; l'app Python non si avvia più dai collegamenti.
- [x] 13.1 Importazione una tantum di `history.db` e `settings.db` Python (sola lettura, ripetibile senza doppioni), con test su database di versione 0 e 1.
- [~] 13.2 (MSI costruito: `dist/Universal Video Downloader-1.0.0.msi`, 69 MB, installazione per utente senza amministratore; motore yt-dlp/FFmpeg/Deno NON incluso: si installa al primo avvio con verifica; prova di installazione in «Tocca a te») Pacchetto Windows `.msi` (jpackage) con yt-dlp e FFmpeg inclusi, icona, numero di versione, testi delle licenze (GPL FFmpeg, GPL youtubedl-android, Apache/MIT del resto). Prova di installazione e avvio in «Tocca a te». [F-404…F-409]
- [ ] 13.3 (in attesa: su questo PC non c'è Linux né WSL; il formato Deb è già configurato, si costruisce con `./gradlew :desktopApp:packageDeb` sul PC Linux) Pacchetto Linux `.deb` costruito su Linux; istruzioni macOS (`.dmg`, "Apri comunque", accesso completo al disco per Safari) pronte ma non eseguite (nessun Mac).
- [x] 13.4 (2026-12-11, sì dell'utente: src/, tests/, app.py, avvia.*, requirements*, packaging/ e scripts/build_windows.bat rimossi; restano nella storia git) Pensione dell'app Python: `avvia.bat`/`avvia.vbs`/`avvia.sh` rimossi o rimandati alla nuova app, codice Python spostato fuori dal ramo principale solo dopo un sì dell'utente (resta nella storia git). `CLAUDE.md`, README, LICENSES aggiornati. [F-423, F-424]

## Fase 14 — App Android
Definition of Done: su un telefono Android reale tutte le funzioni del PC (tranne quelle solo-PC elencate) funzionano; aspetto come `finale.html` versione telefono.
- [~] 14.1 (provato sul Mi A3: Condividi → analisi → Scarica → completato a schermo spento → galleria e cronologia; da provare a mano: Cronologia, Apri, Condividi, conversione mp3, «Annulla tutto», permesso notifiche su Android 13+) (da 12.1: anteprima del video assente su PC e telefono, riquadro grigio; Riprova dalla cronologia di link con parametri nascosti può fallire) Scarica con barra "N download · M in corso", apertura dal menu Condividi di altre app, download che continuano a schermo spento (servizio in primo piano con notifica), video in galleria (Movies/).
- [~] 14.2 Accesso con account secondo l'esito di 10.3.
- [~] 14.3 Cronologia e Convertitore come sul PC ("Mostra nella cartella" → "Condividi"/"Apri con").
- [~] 14.4 (menu ⋮ con «Aggiorna motore di download» e «Informazioni»/licenze, tema dal sistema, bersagli ≥ 48 dp e nomi per TalkBack provati nei test di accessibilità con layout telefono; da provare sul telefono) Aggiornamento del motore dall'app, tema dal sistema, bersagli ≥ 48 dp, TalkBack.
- [~] 14.5 (APK per ABI firmati con chiave locale in `dist/`, minify OFF perché non provato sul telefono; installazione da provare) APK firmato per installazione diretta (niente Play Store), istruzioni di installazione in italiano: `docs/android.md`.

## Fase 15 — iPhone e chiusura
- [~] 15.1 (scritta; passi segnati (*) da provare su un iPhone vero) `docs/iphone.md`: guida passo per passo per a-Shell (App Store, gratuita) + yt-dlp + Comando Rapido dal menu Condividi, con conversione in MP4.
- [x] 15.2 (misurato: avvio non cronometrato, segnato nell'analisi) Misure finali confrontate con quelle di partenza di `analysis.md` (passi per compito, contrasti, test, avvio) e aggiornamento di `docs/features.md`.

---

## Pacchetti approvati
<!-- una riga per pacchetto: nome — fase — data. Solo l'utente aggiunge righe qui. -->
- yt-dlp, PySide6, imageio-ffmpeg, pytest — già in uso — 2026-10-17
- Kotlin, Gradle (wrapper), Compose Multiplatform, Room 3 (androidx.room3), kotlinx-coroutines, kotlinx-serialization, youtubedl-android (io.github.junkfood02, con ffmpeg e aria2c), AndroidX/Material 3, JDK 17+, Android SDK command-line tools ed emulatore; binari ufficiali yt-dlp e FFmpeg statico (gyan.dev/BtbN) per desktop — fasi 10-15 — 2026-12-10 (approvati dall'utente in chat)

## Note di deviazione
<!-- decisioni prese in autonomia durante il lavoro: cosa, perché, come tornare indietro -->
- 1.3: la deduplica dei video usa anche il codec (H.264/VP9/AV1) nella chiave, così a pari altezza restano le varianti per codec, ciascuna al bitrate migliore, con il codec nell'etichetta.
- 2.4: i widget che usano `installEventFilter(self)` possono mandare in crash Qt se il garbage collector li distrugge mentre un altro test gira in un event loop; `tests/conftest.py` elimina i widget di primo livello a fine test (fixture `destroy_widgets_between_tests`: senza, il processo andava in crash all'uscita dopo l'ultimo test verde; controllare sempre anche il codice di uscita di pytest, non solo la riga finale). I worker si liberano solo da uno slot nel thread UI (mai da una lambda collegata a `QThread.finished`).
- 2.5: `convert_media` rifiuta un'uscita esistente se `overwrite=False` (ffmpeg `-n` esce con 0 e sembrerebbe un successo).
- 4.2: tolta la scansione di stringhe su tutto il file (polyglot PE, script, archivi in coda) e il controllo "doppia estensione" sui nomi interni: falsi positivi (metadati con testo tipo `powershell.exe`) e valore difensivo quasi nullo (un lettore non esegue il file). Restano: lista bianca estesa (.m4v .3gp .flv .ts .aac .m4b .weba .mka), intestazione MZ/ELF/script, firma coerente con l'estensione, leggibilità FFmpeg, Defender su Windows. Per ripristinare la scansione: `git show fase-3-ok:src/core/security_guard.py`.
- 4.5: se un nome di dominio risolve **anche** a un indirizzo non globale (privato, loopback, CGNAT) viene rifiutato (il piano diceva «tutti»: «anche uno» è più sicuro contro il DNS rebinding). Un nome non risolvibile o lento (>3 s) non blocca: lo segnala yt-dlp. I redirect non sono controllati (rischio accettato).

### Revisione Windows (2026-10-17, dopo la fase 8)
Windows resta la piattaforma principale. Correzioni dopo una rilettura di ciò che cambia rispetto a Linux (test in `tests/test_windows_compat.py`, Windows simulato):
- file bloccati per un attimo da FFmpeg/Defender dopo un annullamento: rimozione e quarantena riprovano (`src/utils/files.py` `remove_file`/`move_file`); il convertitore aspetta la fine di FFmpeg dopo `kill()`;
- percorsi oltre 260 caratteri con titoli lunghi: il titolo nel nome del file si accorcia in base alla cartella (`title_budget`);
- Defender: la minaccia si riconosce dal codice di uscita 2, non dal testo inglese (che su Windows in italiano non compare);
- programmi esterni avviati con `stdin` vuoto (sotto `pythonw.exe` non c'è console);
- `avvia.bat` e `scripts/build_windows.bat` in CRLF (`.gitattributes`); `avvia.bat` ricrea un `.venv` che non funziona su questo PC, prova `py -3.12`, `py -3`, `python`, controlla Python ≥ 3.12 e installa le dipendenze mancanti.
