# Analisi del progetto — incongruenze e falle di progettazione

Data: 2026-10-17 · Codice analizzato: `app.py`, `src/**`, `tests/**`, `README.md`, `LICENSES.md`,
`requirements.txt`, `avvia.bat`, specifica originale `docs/specifica.md`.

Stato di partenza verificato su Linux (venv temporaneo, Python 3.12, yt-dlp 2026.08.19, PySide6 6.12):
**19 test passano**, ma nessun test copre `VideoAnalyzer` né `DownloadManager`, dove stanno i bug più gravi.

Gravità: **C** critico (risultato sbagliato, perdita dati, blocco) · **A** alto · **M** medio · **B** basso.
Ogni voce ha un codice (es. `D1`) usato dal piano in `docs/PROGRESS.md`.

---

## D — Download e scelta dei formati

| ID | G | Dove | Problema |
|----|---|------|----------|
| D1 | **C** | `download_manager.py:93` + `video_analyzer.py:160` | `is_audio_only = "bestaudio" in format_id and "bestvideo" not in format_id`. Ogni formato solo-video diventa `"<id>+bestaudio/best"`, quindi **vale come audio**: chi sceglie "720p" o "1080p" riceve un **MP3** (FFmpegExtractAudio). Verificato con uno script. |
| D2 | A | `video_analyzer.py:151-155` | La deduplica tiene la **prima** occorrenza per `(res, ext, …)`. yt-dlp ordina i formati dal peggiore al migliore, quindi resta la variante **peggiore** (es. audio m4a 48 kbps invece di 129 kbps; 720p avc1 invece di av01 a bitrate più alto). Verificato. |
| D3 | A | `video_analyzer.py:160` | Il ripiego `/best` in `"<id>+bestaudio/best"` scarica un'altra qualità **senza dirlo**. `+bestaudio` può scegliere opus/webm e infilarlo in un mp4 (`merge_output_format: mp4`): il file si apre male in alcuni lettori Windows. |
| D4 | A | `video_analyzer.py` / `download_manager.py` | Senza FFmpeg le voci "Migliore qualità" (serve l'unione) e "Solo audio MP3" (serve la conversione) restano selezionabili: l'etichetta promette MP3/MP4 e il risultato è diverso, oppure c'è un errore. La specifica chiede "FFmpeg mancante → segnalare il componente". |
| D5 | A | `video_analyzer.py:49` / `download_manager.py:166` | Playlist, dirette (`is_live`) e formati DRM (`has_drm`) non sono riconosciuti. Un URL di sola playlist con `noplaylist` scarica **tutta la playlist** e poi `prepare_filename(info)` dà un percorso sbagliato → "file non trovato". Una diretta non finisce mai. |
| D6 | M | `download_manager.py:167-174` | Il percorso finale è ricostruito con `prepare_filename` + l'ipotesi `.mp3`. Il percorso vero sta in `info["requested_downloads"][i]["filepath"]`. Fragile con unioni, correzioni (Fixup) e post-processori. |
| D7 | A | `download_manager.py:232-245` | La pulizia dopo annullamento/errore conosce solo l'**ultimo** file visto dall'hook: con video+audio separati il primo flusso già completato (`*.f137.mp4`) resta sul disco; i file `*.part-Frag*` non vengono rimossi. |
| D8 | M | `download_manager.py:18,121` | Annullamento con un'eccezione propria lanciata dall'hook: yt-dlp prevede `yt_dlp.utils.DownloadCancelled`. Durante l'unione o la conversione FFmpeg (post-processori) l'hook non viene chiamato → **non si può annullare**. Da verificare con un test se yt-dlp incapsula l'eccezione in `DownloadError` (l'annullamento apparirebbe come errore). |
| D9 | B | `download_manager.py:74` | `download()` rimette `_cancel_requested = False` all'inizio: un "Annulla" premuto nei primi istanti si perde. |
| D10 | M | `download_manager.py:51` | Lo spazio libero minimo è fisso (100 MB) e ignora la dimensione stimata del formato scelto. |
| D11 | M | `download_manager.py:98-99` | `quiet` + `no_warnings` buttano via gli avvisi di yt-dlp (unione impossibile, formati mancanti…). Nessun `logger` passato a yt-dlp. |
| D12 | M | `download_manager.py:132-159` | Avanzamento: con due flussi la barra va 0→100 due volte e al primo `finished` compare già "Finalizzazione…". Totale ignoto → 0 % fisso (servirebbe la barra indeterminata). Nessun limite alla frequenza dei segnali verso la UI. |
| D13 | A | ambiente | yt-dlp recente richiede un **runtime JavaScript** (deno predefinito; supportati anche node, bun, quickjs) per YouTube completo. Su questo PC c'è `node` ma non `deno`, e il programma non passa `js_runtimes`: YouTube può dare pochi formati o fallire. Da verificare con un URL vero. |
| D14 | B | `video_analyzer.py:83` | `platform` = `extractor_key` ("Youtube") mentre `URLManager.detect_platform` dà "YouTube": nomi incoerenti in cronologia; `detect_platform` è calcolato e poi scartato. |
| D15 | B | `download_manager.py:176,230` | `DownloadManagerError` interno ricatturato dal `except Exception` e passato a `translate_error` → messaggi doppi ("Impossibile completare il download: Errore: …"). |

## P — Portabilità (il progetto è nato su Windows, si sviluppa su Linux)

| ID | G | Dove | Problema |
|----|---|------|----------|
| P1 | **C** | `download_widget.py:273,486` · `converter_widget.py:496` · `history_widget.py:210,222,229` | `os.startfile` esiste solo su Windows: su Linux/macOS "Apri", "Apri cartella", ▶ e 📁 vanno in crash (`AttributeError`). Usare `QDesktopServices.openUrl(QUrl.fromLocalFile(...))`. |
| P2 | A | `.venv/` · `avvia.bat` | Il `.venv` è un ambiente **Windows** di un altro PC (`%USERPROFILE%\...`): inutilizzabile qui. Nessun avvio per Linux. — superato 2026-12-10: il `.venv` è di questo PC. `avvia.bat`: se `pip install` fallisce il venv resta a metà e non viene più ricreato; `pythonw` nasconde ogni errore. |
| P3 | A | 5 file | `downloads/` e `logs/` calcolati da `__file__` (cartella del programma) in 5 punti duplicati. Con PyInstaller `__file__` punta alla cartella temporanea `_MEIPASS` (download e cronologia spariscono); in `Program Files` non si può scrivere. Servono cartelle utente (`QStandardPaths`). |
| P4 | M | `media_processor.py:54` · `security_guard.py:81-88` · `main_window.py:24` | `bin/ffmpeg.exe`, percorsi Defender `C:/…`, font "Segoe UI": solo Windows; il banner "Antivirus Defender in tempo reale" compare anche dove Defender non c'è (promessa falsa). |
| P5 | M | `media_processor.py:19-33` | Monkey-patch globale di `yt_dlp.utils.Popen.__init__` all'import del modulo: effetto collaterale nascosto, dipende dall'ordine degli import, si rompe se yt-dlp cambia la firma. |
| P6 | **C** | `media_processor.py:112,153,196,332` · `security_guard.py:265` | `subprocess` con `text=True` senza `encoding`: su Windows usa cp1252, l'output UTF-8 di FFmpeg con nomi giapponesi/emoji contiene byte non decodificabili (0x81, 0x8D, 0x8F, 0x90, 0x9D) → `UnicodeDecodeError`, ingoiato in `get_media_info` (durata "sconosciuta") o trasformato in errore di conversione. La specifica chiede prove con caratteri accentati. |

## M — Media processor e convertitore

| ID | G | Dove | Problema |
|----|---|------|----------|
| M1 | **C** | `media_processor.py:332-373` | **Stallo**: `stderr=PIPE` non viene mai letto durante la conversione. FFmpeg scrive statistiche su stderr di continuo; quando il buffer (~64 KB) si riempie FFmpeg si blocca, stdout si ferma, il ciclo aspetta per sempre. Conversioni lunghe = programma bloccato. Serve `-nostats -loglevel error` e/o la lettura di stderr in un thread. |
| M2 | **C** | `converter_widget.py:355-358` + `media_processor.py:151,195` | `get_media_info` è chiamato **nel thread della UI** a ogni modifica del campo di testo e lancia `ffmpeg -i file -f null -`, cioè **decodifica tutto il file** (timeout 10 s) solo per leggere la durata: interfaccia congelata fino a 10 s, viola la regola "niente lavoro pesante nel thread UI" della specifica. Basta `ffmpeg -i file` (legge solo l'intestazione) in un worker. |
| M3 | A | `media_processor.py:293` (`-y`) | La conversione **sovrascrive senza chiedere** un file esistente con lo stesso nome (es. `canzone.mp3` già presente). Perdita di dati. La specifica: "File già esistente → chiedere se rinominare o sostituire". |
| M4 | M | `converter_widget.py` / `media_processor.py:296-328` | Opzioni mostrate ma ignorate: bitrate per OGG (usa `-q:a 5`), bitrate e qualità per WebM (CRF 32 fisso); `opus`/`wma` nell'insieme dei formati audio ma non offerti (wma finirebbe con l'encoder mp3). Si può scegliere "audio" per un file senza traccia audio o "video" per un file solo audio → errore FFmpeg invece di un avviso. |
| M5 | B | vari | Codice morto o duplicato: `merge_media` mai usato (unisce yt-dlp), `video_quality_row_widget`, `open_converter_with_file` mai chiamato; `_get_silent_kwargs` copiato 3 volte; formattazione di dimensioni (4 copie) e durata (3 copie). |
| M6 | B | `converter_widget.py:366` | Il commento dice "cartella di destinazione = cartella del file se vuota", ma il campo è sempre precompilato: il ramo non scatta mai. |

## S — Sicurezza (proporzionalità e promesse)

| ID | G | Dove | Problema |
|----|---|------|----------|
| S1 | A | `security_guard.py:182-235` | La "scansione profonda" cerca stringhe di byte (`<script`, `cmd.exe /c`, `PK\x03\x04` negli ultimi 512 KB, `PE\0\0…`) dentro dati compressi e metadati. Sono possibili **falsi positivi** e la reazione è **cancellare il file dell'utente** senza possibilità di recupero. Valore difensivo basso: un file multimediale non viene eseguito. |
| S2 | A | `security_guard.py:122-139` | La lista bianca delle estensioni non contiene formati che yt-dlp produce davvero (`.m4v`, `.3gp`, `.flv`, `.ts`, `.aac`, `.mhtml`…) → il download riuscito viene **cancellato**. Un file HLS salvato `.mp4` senza correzione FFmpeg inizia con `0x47` (MPEG-TS) → firma "non valida" → cancellato. Il controllo "doppia estensione" è inutile: il nome lo decide il nostro modello `outtmpl`, ma un titolo tipo `Foo.zip.bar` lo fa scattare. |
| S3 | M | `security_guard.py:256-286` | La "validazione FFmpeg" decodifica tutto il file con timeout 12 s: su un video lungo scade e viene **saltata in silenzio**, dopo aver consumato 12 s di CPU. |
| S4 | M | `download_widget.py:189,461` | Testi che promettono troppo: "Scudo Difensivo Potenziato… Antivirus Defender in tempo reale", "verificato (Nessuna minaccia)". Su Linux Defender non c'è; i controlli non sono un antivirus. |
| S5 | M | `url_manager.py:56-68` | Il filtro anti-reti-private controlla solo IP letterali e `localhost`: nomi che risolvono su IP privati (`router.local`, `127.0.0.1.nip.io`) e IP in forma decimale (`http://2130706433/`) passano; i redirect non sono controllati. Per un'app desktop personale il rischio è basso, ma la specifica 7.1 lo chiede: risolvere il nome e controllare gli IP, oppure documentarlo come rischio accettato. |
| S6 | B | `download_widget.py:393-396` | Le miniature si scaricano da qualsiasi URL dato dall'estrattore, senza limiti di dimensione né timeout. |

## U — Stato dell'interfaccia e thread

| ID | G | Dove | Problema |
|----|---|------|----------|
| U1 | **C** | `main_window.py` | Manca `closeEvent`: chiudendo la finestra durante un download o una conversione il `QThread` viene distrutto mentre gira ("QThread: Destroyed while thread is still running") → arresto anomalo, file parziali, riga di cronologia ferma a "in corso". |
| U2 | A | `download_widget.py:325-337,363` | Durante analisi e download il campo URL e "Incolla" restano attivi. Cambiare URL mentre il download gira azzera `current_metadata` e la UI; un'analisi che finisce dopo un cambio di URL mostra dati di un **altro** video e Invio può scaricarlo. Il confronto URL usa sottostringhe (`url in webpage_url`): un URL troncato vale come "lo stesso". |
| U3 | M | `download_widget.py:393-410` | Miniature: la risposta di un'analisi precedente può arrivare tardi e sovrascrivere quella nuova; la miniatura non viene azzerata all'inizio di una nuova analisi. |
| U4 | M | `worker.py:15,37,86` | Il segnale personalizzato `finished` **oscura** il `QThread.finished` nativo (firma diversa): trappola nota di PySide; impedisce di collegare la pulizia del thread a fine esecuzione. Rinominare (`succeeded`). |
| U5 | M | `worker.py:57` + `download_manager.py:43` | `DownloadWorker` crea un `DownloadManager` che crea un **suo** `HistoryManager()` sul DB predefinito, mentre il convertitore riceve quello della finestra. Due fonti di verità; nei test il download scrive nel DB vero. |
| U6 | M | ovunque | Nessuna preferenza salvata (cartella, browser per i cookie, ultima qualità) — la specifica prevede "SQLite: cronologia e preferenze". |
| U7 | M | `app.py` | Logging mai configurato (nessun file di log nonostante `logs/`), nessun `sys.excepthook`: con `pythonw` ogni eccezione non gestita è invisibile. La specifica chiede un log locale degli errori tecnici. |
| U8 | B | `url_manager.py:81` | `translate_error` sta nell'URL Manager ma traduce errori di rete/download: responsabilità nel modulo sbagliato. |

## H — Cronologia

| ID | G | Dove | Problema |
|----|---|------|----------|
| H1 | A | `history_manager.py` | Righe "in corso" orfane: se il programma si chiude o va in crash durante un download, la riga resta "In corso" per sempre. Nessun recupero all'avvio. |
| H2 | M | `history_manager.py` / `converter_widget.py:461` | Download e conversioni nella stessa tabella senza un campo `kind`: la conversione mette un percorso locale nella colonna `url` e "Conversione: …" nel titolo. Nessuna versione di schema / migrazione: aggiungere colonne romperà i DB esistenti. |
| H3 | M | `history_widget.py` | Mancano "Riprova" per i download falliti/annullati (la specifica: "consentire un nuovo tentativo") e "Converti" (esiste `open_converter_with_file` ma nessuno lo chiama). Limite fisso di 100 righe. |
| H4 | B | `history_manager.py:13-23` | Un DB corrotto blocca l'avvio con un'eccezione non gestita. |

## T — Test

| ID | G | Problema |
|----|---|----------|
| T1 | A | Nessun test per `VideoAnalyzer._parse_formats` (la specifica prevedeva `tests/test_video_analyzer.py`) né per `DownloadManager` (con yt-dlp finto): D1 e D2 sono passati inosservati. |
| T2 | M | I test che creano `MainWindow()` scrivono nel **DB vero** `logs/history.db` e creano `downloads/` nel progetto. |
| T3 | B | Fixture `qapp` duplicata in due file (manca `conftest.py`); `QT_QPA_PLATFORM` impostato dentro la fixture invece che prima di ogni import Qt. |
| T4 | B | Nessun test per `translate_error`, annullamento, cartelle con spazi e caratteri accentati (richiesti dalla specifica, Fase 7). |

## R — Repository, documentazione, distribuzione

| ID | G | Problema |
|----|---|----------|
| R1 | A | La cartella non è un repository git: nessuno storico, nessun punto di ripristino. |
| R2 | M | `README.md` non allineato: struttura senza `converter_widget`, `security_guard`, `test_converter`, `test_security_guard`; "Solo audio MP3/M4A" (solo MP3); solo Windows; promesse di sicurezza eccessive (S4). |
| R3 | M | `requirements.txt`: `pytest` tra le dipendenze di esecuzione; nessun file `requirements-dev.txt`/`pyproject.toml`; nessun meccanismo per **aggiornare yt-dlp**, che si rompe spesso (specifica 7.3 e "Aggiornamento componenti"). |
| R4 | M | Distribuzione: la specifica prevede PyInstaller, non c'è né `.spec` né script. `LICENSES.md` non nomina imageio-ffmpeg (BSD-2) né il fatto che il binario FFmpeg incluso è una build **GPL** (obblighi se si distribuisce l'eseguibile). |
| R5 | B | File estranei: `comando chat.txt` (ID di conversazione di un altro strumento), `__pycache__/` nella radice, permessi 0777 su tutti i file (copiati da Windows). La specifica è in `note.txt` invece che in `docs/`. (fatto: ora `docs/specifica.md`) |

## F — Funzioni della specifica (`docs/specifica.md`) mancanti

| ID | G | Funzione | Stato |
|----|---|----------|-------|
| F1 | M | Coda di download con limite di download simultanei (Fase 6) | assente |
| F2 | M | File già esistente: chiedere se rinominare o sostituire (Fase 5) | assente (yt-dlp salta in silenzio, il convertitore sovrascrive: M3) |
| F3 | M | Aggiornamento del motore yt-dlp (§1.2, §7.3) | assente |
| F4 | B | Ripresa dei download interrotti | non esposta (yt-dlp la supporta con `continuedl`, ma la pulizia cancella i `.part`) |
| F5 | B | Interfaccia multilingua it/en | facoltativa, fuori dal piano |
