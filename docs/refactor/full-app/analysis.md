# Refactor full-app — analisi

Data: 2026-12-09 · Commit di partenza: 35c0459 (+ modifica non salvata: riconoscimento Zoom in `url_manager.py`)
Ambito: tutto il programma. Tipi: features, data, deps, structure, platform, build, flows, ui, copy, docs.
Inventario funzioni: `docs/features.md` (FE-01…FE-65).

## Misure di partenza
- `src/` 5.131 righe; file più grandi: `download_widget.py` 792, `converter_widget.py` 703, `main_window.py` 444.
- Funzioni più lunghe: `DownloadManager.download` 228, `DownloadWidget._init_ui` 249, `ConverterWidget._init_ui` 238, `_parse_formats` 139, `load_history` 126, `convert_media` 105.
- Test: 24 file, 227 funzioni di test (non eseguiti in questa analisi: da misurare nella fase rete di sicurezza).
- Stile: 43 `setStyleSheet` inline + foglio globale di 213 righe; ~75 colori esadecimali distinti; 35 altezze fisse in pixel; 0 `setAccessibleName`; 0 scorciatoie da tastiera.
- Versioni installate (.venv) vs ultime (pip index, 2026-12-09): yt-dlp 2026.8.19 → 2026.12.6; PySide6 6.12.0 → 6.12.1; imageio-ffmpeg 0.6.0 → 0.8.2; pyinstaller assente (ultima 6.22.3).
- Passi per compito (dall'avvio): scaricare 4-5 · coda 3/video · convertire 6-7 · riaprire vecchio 2 · riprovare fallito 4-5 · login Instagram/X 3-4.

## Sintesi per area
- **Dati**: base solida (schema versionato, recupero che non cancella mai, log a rotazione). Ma una cronologia sana può essere spostata via per errore (F-301, F-302) e le password nei link (Zoom `?pwd=`) restano in chiaro (F-304, F-305).
- **Funzioni e percorsi**: due modi di scaricare con regole diverse (F-201); gli errori della coda si vedono solo passando il mouse (F-206); il browser per il login va riscelto a ogni avvio (F-202); "Riprova" perde la qualità (F-210).
- **Aspetto**: stile "editor da programmatore" scuro, fisso anche con Windows chiaro, colori sparsi in 40 punti, emoji come icone, quattro riquadri numerati dello stesso peso, opzioni cookie in primo piano (F-01…F-10).
- **Accessibilità**: nessun segno di dove si trova la tastiera, pulsanti-emoji muti per lo screen reader, bersagli da 26 px, contrasti sotto soglia (F-11…F-18).
- **Testi**: URL/collegamento/link, Download/Scarica, Rimuovi/Elimina/Cancella usati per la stessa cosa; errori tecnici mostrati crudi (F-24…F-31).
- **Codice**: sano e ben protetto (thread, cookie, test isolati); debito = funzioni lunghe e poco codice morto (F-101…F-120).
- **Distribuzione Windows**: lontana dal funzionare (mai provata, senza icona, versione, piano per aggiornare yt-dlp nell'eseguibile) (F-405…F-409); difetto reale in `avvia.bat` (F-413).
- **Documenti**: `CLAUDE.md` dice di non usare il `.venv` che invece è di questo PC (F-421); riferimenti a `note.txt` superati (F-422).

## Reperti per priorità
Formato: `F-NN · area · titolo · dove · prova · danno · impatto · rischio · costo · proposta`.

### Priorità 1 — impatto alto, costo basso
- F-301 · data · Migrazione interrotta svuota la cronologia · `history_manager.py:72-79,34-38` · ALTER TABLE in autocommit: kill dopo il primo ADD COLUMN → al riavvio "duplicate column" → DB sano spostato in `.corrupt-*` · cronologia vuota · H · L · S · ogni migrazione in BEGIN…COMMIT con `user_version`; test di migrazione parziale (comportamento autocommit da verificare col test)
- F-302 · data · Qualsiasi OperationalError = "corrotto" · `history_manager.py:36`, `settings_manager.py:190` · anche "database is locked"/disco in sola lettura; su Windows `os.replace` di un file aperto → PermissionError non gestito all'avvio · dati nascosti o crash · M · L · S · spostare via solo se `quick_check` fallisce, altrimenti messaggio
- F-413 · build · `avvia.bat` dopo la chiusura riesegue la creazione del venv · `avvia.bat:48-51` · dopo `pause` manca `exit /b`, si cade in `:crea_venv` (verificato leggendo il file) · lavoro inutile a ogni chiusura, rischio venv con altro Python · M · M · S · `exit /b 0` dopo `pause`
- F-304 · privacy · Link con password salvati in chiaro · `history_manager.py:94-97`, `history_widget.py:137` · `?pwd=` di Zoom resta in cronologia e nel tooltip · password di riunioni visibili · M · M · S · togliere parametri segreti noti (pwd, token, sig, key, password) prima di salvare/mostrare
- F-305 · privacy · Stessi link nel registro e nei messaggi d'errore · `ytdlp_logging.py:17-21`, `errors.py:55` · RedactFilter copre solo i cookie · segreti nel file di log · M · M · S · estendere RedactFilter e `translate_error` agli stessi parametri
- F-206 · features · Errori della coda quasi invisibili · `queue_panel.py:_style_status` · motivo solo nel tooltip · un download fallito passa inosservato · H · L · S · testo dell'errore nella riga
- F-202 · features · Browser per il login dimenticato a ogni avvio · `download_widget.py:329,390` · `browser` azzerato se l'interruttore è spento, `cookie_file` salvato sempre · Instagram/X falliscono finché non si riseleziona · M · L · S · ricordare sempre, togliere l'interruttore (cambio di comportamento: da approvare)
- F-421 · docs · `CLAUDE.md` vieta l'ambiente che funziona · `CLAUDE.md:5,14-19` · `.venv/pyvenv.cfg` punta a questo PC · agenti senza comandi validi su Windows · H · L · S · comandi Windows come principali, Linux secondario
- F-13 · a11y · Nessun indicatore di focus · `main_window.py:122-141` · solo `QLineEdit:focus` · chi usa la tastiera non vede dove si trova · H · L · S · `:focus` con contorno 2 px
- F-14 · a11y · Pulsanti-emoji senza nome · `history_widget.py:185-239`, 0 `setAccessibleName` · lo screen reader legge "freccia" · H · L · S · nome accessibile = tooltip
- F-05 · ui · Cookie e sessioni in primo piano · `download_widget.py:47-125` · 7 controlli nel primo riquadro · confonde chi non sa cosa sia un cookie · H · L · S · sezione "Accesso con account" chiusa
- F-07 · ui · Altezze fisse in pixel · 35 `setFixedHeight/Size` · a 150-200% il testo viene tagliato · H · L · S · altezze minime, un valore per tipo
- F-06 · ui · Stile senza selettore applicato ai figli · `download_widget.py:~290`, `converter_widget.py:263` · bordi dentro bordi · M · L · S · aggiungere selettore
- F-11 · a11y · Contrasti insufficienti · `main_window.py:155` 3.27:1, `:139` 2.70:1, `:40` 1.93:1 · testo quasi invisibile · M · L · S · schiarire
- F-17 · a11y · Stato solo a colori, "Annullato" e "Interrotto" stesso arancione · `history_widget.py:158-174`, `queue_panel.py:208` · M · L · S · colori distinti + simbolo
- F-09 · ui · Verde/rosso/giallo puri nella coda · `queue_panel.py:208-213` · aspri, giallo illeggibile su chiaro · M · L · S · colori del tema
- F-24/F-25/F-26 · copy · Stesso concetto con più nomi · URL/collegamento/link; Download/Scarica/Scaricamento; Rimuovi/Elimina/Cancella/Svuota; Annulla/Interrompi · l'utente pensa siano cose diverse · M · L · S · glossario unico (round 3)
- F-27/F-28/F-30 · copy · Gergo ("JS", "yt-dlp", "Rilevato (Attivo)"), "Attendi"/"Aspetta", "..." vs "…", "!" · M · L · S · italiano semplice, un solo stile
- F-18 · a11y · Dialogo finale con ruoli invertiti (Esc = OK) · `download_widget.py:330`, `converter_widget.py:610` · L · L · S · "Apri cartella" azione, "Chiudi" su Esc
- F-207 · flows · Convertitore senza FFmpeg dà errore generico · `main_window.py:362` · M · L · S · avviso chiaro e pulsante disattivato
- F-303/F-414 · platform · Due finestre aperte insieme · `main_window.py:246-247`, `app.py` · la seconda segna "Interrotto" i download della prima; scritture concorrenti · M · M · S · una sola istanza (QLockFile): la seconda porta avanti la prima
- F-115 · data · SQLite senza WAL e timeout 5 s · `history_manager.py:42` · "database is locked" con più download · L · L · S · WAL + timeout 15
- F-107/F-108 · bug · Riconoscimento Zoom non ancorato e senza test (modifica non salvata) · `url_manager.py:30` · "evilzoom.us" riconosciuto · L · L · S · confronto sul nome host + test
- F-418 · platform · Nessuna icona né identità sulla barra di Windows · `app.py:15-27` · finestra raggruppata sotto "Python" · M · L · S · AppUserModelID + icona
- F-417 · platform · Nessun avviso a fine download se minimizzato · grep QSystemTrayIcon = 0 · M · L · M · `QApplication.alert` (lampeggio barra) + messaggio di sistema
- F-309 · exit · Nessun "Apri cartella dati" · `main_window.py:324` · cronologia persa cambiando PC · L · M · S · voce di menu
- F-308 · growth · Quarantena senza interfaccia né limite · `security_guard.py:258-278` · un falso positivo (video vero) non si ritrova · M · L · S · percorso nella riga "bloccato" + "Apri quarantena"
- F-401/F-402 · deps · Nessuna versione bloccata; yt-dlp locale vecchio di 4 mesi · `requirements.txt:1-3` · siti cambiano spesso → download rotti · H · L · S · file di vincoli per la build; aggiornare il venv
- F-422 · docs · Riferimenti a `note.txt` superati · `PROGRESS.md:4`, `ANALISI.md:4,106,108` · L · L · S · sostituire

### Priorità 2 — impatto alto o medio, costo medio
- F-201 · features · Due modi di scaricare con regole diverse · `download_widget.py:682` vs `queue_panel.py` · "Avvia Download" ignora limite, avvisi ed errori della coda · H · M · M · un solo percorso: tutto passa dalla coda (cambio di comportamento: da approvare)
- F-01 · ui · Solo tema scuro, ignora Windows · `main_window.py:22,253` · dialoghi di sistema chiari in mezzo all'app nera · H · M · M · seguire il tema di sistema (chiaro + scuro)
- F-02/F-08 · ui · Colori e misure sparsi · 43 stili inline, ~75 colori, 6 dimensioni testo, 4 raggi · H · M · M · un solo foglio di stile con pochi valori
- F-03 · ui · Emoji come icone · `converter_widget.py:91…`, `history_widget.py:48…` · look amatoriale, diverso per sistema · H · L · M · icone SVG monocromatiche locali
- F-04 · ui · Gerarchia piatta, pulsante principale in fondo · `download_widget.py:47,129,173,196` · molto scorrere · H · L · M · link+Analizza in alto, Scarica sempre visibile, passi inattivi nascosti
- F-29 · copy · Errori tecnici mostrati crudi · `download_widget.py:261,345`, `converter_widget.py:627` · H · L · M · frasi con rimedio, dettaglio dietro "Mostra dettagli"
- F-205 · features · Popup a fine operazione · `download_widget.py:731,788`, `converter_widget.py:570-639` · interrompono; la coda non li mostra · M · L · S · messaggio in riga di stato con "Apri"; popup solo per errori (da approvare)
- F-210/F-306 · flows · "Riprova" perde la qualità · `main_window.py:437`, `history_widget.py:212` · `format_id` salvato ma mai letto · M · L · M · riprovare con lo stesso formato
- F-211 · flows · Cronologia senza ricerca e senza stato vuoto · `history_widget.py:107` · M · L · M · campo di ricerca + testo "Nessun download ancora"
- F-307 · growth · File parziali mai ripuliti · `download_manager.py:293-297` · GB accumulati nella cartella Video · M · M · S · all'avvio proporre di eliminare parziali vecchi
- F-406/F-407/F-405/F-408 · build · Eseguibile Windows mai costruito, senza icona né versione; FFmpeg forse non trovato · `packaging/uvd.spec:5,13,14,26` · H · M · M · costruirlo, provarlo, aggiungere icona e numero di versione
- F-409 · build · Nell'eseguibile yt-dlp non si aggiorna · `updater.py:25` · si rompe dopo qualche settimana · H · M · M · scaricare yt-dlp nella cartella dati (decisione tecnica nel round 2)
- F-404 · deps · Licenze GPL/LGPL non incluse nella build · `LICENSES.md`, spec `datas=[]` · M · M · S · copiare i testi di licenza nella build
- F-412 · build · `avvia.vbs` nasconde ogni errore · `avvia.vbs:14` · se l'ambiente è rotto non appare nulla · M · L · S · se Python non parte, ripiegare su `avvia.bat`
- F-16 · a11y · Nessuna scorciatoia · 0 QShortcut · M · L · S · Ctrl+1/2/3 schede, mnemonici
- F-15 · a11y · Bersagli da 26 px, ✕ accanto a ▶ · `history_widget.py:187…` · M · M · S · 32 px con spazio
- F-10 · ui · Colonne fisse della cronologia occupano 683 di 780 px · `history_widget.py:88-93` · titolo troncato · M · L · S · togliere colonna ID, azioni in menu
- F-21/F-23 · perf · Cronologia ricostruita con widget e stili per riga · `history_widget.py:107-248` · scatti con molte righe · M · L · M · un solo stile globale; vista con delegate
- F-20/F-19 · perf · Import di yt-dlp e controlli FFmpeg/JS prima di mostrare la finestra · `app.py:13`, `main_window.py:254-255` · avvio percepito lento (non misurato) · M · L · M · caricare yt-dlp al primo uso, controlli in un worker; misurare prima
- F-204 · features · Login sparso in 4 punti, nessuna spiegazione su cookies.txt · FE-17…20 · M · L · M · un blocco "Accesso con account" con una riga di spiegazione
- F-203 · features · Due cartelle di salvataggio separate (Scarica/Convertitore) · FE-25/50 · M · L · S · `ask`
- F-118 · tests · `convert_media` quasi senza test · `tests/test_media_processor.py` 1 test · M · M · M · test dell'annullamento con processo finto
- F-106 · bug · Analisi non annullabile: alla chiusura attesa 10 s poi `terminate()` · `worker.py:35-49,210-236` · può far cadere Qt · M · M · M · non terminare mai: ignorare il risultato
- F-101/F-103 · structure · Funzioni lunghissime (`download` 228, `_parse_formats` 139, `convert_media` 105) · M · M · M · dividere in passi, con i test esistenti come rete
- F-423 · docs · Stessi fatti in 5 documenti · README, CLAUDE.md, LICENSES, PROGRESS, ANALISI · M · L · M · comandi solo in CLAUDE.md; ANALISI archiviata a fasi chiuse

### Priorità 3 — impatto basso
- F-102 · structure · `_init_ui` da 238-249 righe · L · L · M · un metodo per blocco (si fa insieme al rifacimento grafico)
- F-104/F-105 · structure · Annullamento fatto in due modi; `except (X, Exception)` senza traccia nel log · `worker.py:48,101,167` · L · L · S · `logger.exception`, un solo schema
- F-109/F-213 · dead · `_get_selected_browser`, `reveal_in_folder` mai chiamati · `download_widget.py:485`, `opener.py:16` · L · L · S · eliminare (o usare `reveal_in_folder` per "Mostra nella cartella")
- F-110 · dead · `remove_file_handlers` usato solo dai test · `logging_setup.py:51` · L · L · S · spostarlo nei test
- F-111 · bug · Errori di Defender registrati solo in debug · `security_guard.py:213-217` · L · L · S · livello warning
- F-112 · security · Lista DANGEROUS_EXTENSIONS ridondante · `security_guard.py:42-48` · L · L · S · tenere solo la lista ammessa
- F-119 · structure · Chiavi delle impostazioni come stringhe sparse · L · L · S · costanti in `config.py`
- F-22 · perf · Ciclo di attesa "per i test" nel widget reale · `converter_widget.py:469-487` · L · M · S · spostarlo nei test
- F-31 · copy · Testi sparsi in 6 file · L · L · M · modulo `strings.py` solo per i termini del glossario
- F-208 · features · Conversioni fallite non in cronologia · `converter_widget.py:570` · L · L · S · rethink
- F-209 · features · Pulsante "Aggiorna" cronologia ridondante · `history_widget.py` · L · L · S · rimuovere (da approvare)
- F-212 · features · Conferma per togliere una riga che non cancella il file · `history_widget.py:283` · L · L · S · `ask`
- F-215 · features · Nessuna schermata Impostazioni (11 preferenze in 3 schede) · L · L · M · `ask`
- F-216 · flows · Nessuna guida al primo avvio / stato offline · L · L · S · testo guida nello stato vuoto
- F-214 · features · Invio scarica con la qualità preselezionata · `download_widget.py:533` · L · L · S · keep
- F-310/F-311/F-313/F-314 · data · indice inutilizzato; date senza fuso; conversione salvata in 2 passi; vecchio DB del progetto ricopiato se il nuovo manca · L · L · S · solo F-313 e F-314 (rinominare il vecchio file dopo la copia)
- F-120 · security · Controllo indirizzi interni: timeout = consentito (documentato) · `url_manager.py:111-118` · L · L · S · nessuna azione
- F-410/F-411/F-415/F-419/F-420 · build/platform · build nel venv di sviluppo; avvio con Python vecchio; sospensione; commento DPI vecchio; niente trascinamento link nella scheda Scarica · L · L · S · solo F-419 (commento) e F-420 (opzionale)
- F-424 · docs · `comando chat.txt`, `__pycache__/` nella radice · L · L · S · pulizia

### Già a posto (nessuna azione)
F-113 updater sicuro · F-114 cookie mai nei log · F-116 segnali tardivi gestiti · F-117 test isolati · F-312 percorsi assoluti gestiti · F-315 eliminare righe non tocca i file · F-316 log limitati · F-318 impostazioni salvate in modo sicuro · F-319 recupero che non cancella · F-320 vecchi DB migrati · F-403 dipendenze tutte dichiarate · F-416 chiusura durante download gestita.

## Choices
Ambito allargato dall'utente il 2026-12-10: app su ogni dispositivo, ciascuna autonoma (nessun server), dati locali, Android con tutte le funzioni. Vedi `docs/decisioni.md` (righe 2026-12-10).

**Scelti dall'utente (cambi di comportamento)**: F-201 un solo modo di scaricare · F-205 niente popup a fine operazione · F-210/F-306 Riprova con la stessa qualità · F-202 browser riconosciuto da solo e ricordato, elenco completo (Chrome, Edge, Firefox, Brave, Opera, Vivaldi + Safari, Chromium) · tema che segue il sistema (F-01).

**Scelti da me (tecnici, rischio basso prima)**:
- Dati: F-301, F-302, F-303/F-414, F-115, F-313, F-314, F-307, F-308, F-309.
- Privacy: F-304, F-305.
- Build/avvio: F-413, F-412, F-401/F-402, F-404, F-405…F-409 (versione installabile Windows, poi Linux e macOS), F-418, F-419.
- Aspetto/accessibilità/testi (dopo la direzione grafica): F-01…F-11, F-13…F-18, F-24…F-30, F-207, F-211, F-216, F-417, F-21/F-23.
- Codice: F-104/F-105, F-106, F-107/F-108, F-109/F-213, F-110, F-111, F-112, F-118, F-119, F-22, F-101/F-103 (solo dove il lavoro sopra li tocca), F-102 (insieme al rifacimento grafico).
- Documenti: F-421, F-422, F-423, F-424.

**Rimandati**: F-20/F-19 (velocità di avvio: prima misurare, si fa solo se > 1 s) · F-31 (catalogo testi: solo il glossario) · F-420 trascinare un link (facile ma non chiesto).
**Decisi da me sui reperti `ask`**: F-203 una sola cartella di salvataggio predefinita, il convertitore propone la cartella del file d'origine (oggi già così di fatto) → nessun cambiamento visibile · F-209 il pulsante "Aggiorna" cronologia sparisce perché la lista si aggiorna da sola (rientra nel rifacimento grafico approvato: "cambia pure") · F-212 la conferma per togliere una riga resta (innocua) · F-215 nessuna schermata Impostazioni nuova: le preferenze restano vicino a dove servono.
**Scartati**: F-120, F-214 (tenere), F-310, F-311, F-312, F-410, F-411, F-415 (nessun danno reale).

**Intoccabili**: nessuno lato utente (D: "cambia pure"). Tecnici: cronologia e impostazioni esistenti si conservano (solo migrazioni con test, mai cancellazioni); cartella dati per utente invariata (`%LOCALAPPDATA%\UniversalVideoDownloader`, `~/.local/share/...`); il programma non aggira DRM (specifica §7.2); nessun cookie o password nei log.

## Target

### Piattaforme (ricerca 2026-12-10, fonti nel riepilogo sotto)
| Piattaforma | Come | Note verificate |
|---|---|---|
| Windows, Linux, macOS | App attuale Python + PySide6, una versione installabile PyInstaller per sistema (`--onedir`) | macOS senza firma: "Apri comunque" in Impostazioni › Privacy (da Sequoia il clic destro non basta; idownloadblog 2024-08-07); cookie di Safari richiedono "Accesso completo al disco" |
| Android | App nativa Kotlin + Jetpack Compose nella cartella `android/`, motore `youtubedl-android` (io.github.junkfood02, 0.18.x, GPL-3.0: yt-dlp + Python + FFmpeg + aria2c inclusi, yt-dlp aggiornabile dall'app). Cronologia e impostazioni in SQLite locale (Room) | App di riferimento con lo stesso motore: Seal, YTDLnis (GPL-3.0, attive). ffmpeg-kit ritirato (repo archiviato 2026-07-02): il convertitore usa l'FFmpeg incluso in youtubedl-android (da provare con uno spike prima di costruirci sopra) |
| iPhone | Non coperto da un'app nostra (in attesa della risposta dell'utente) | App Store: linea guida 5.2.3 vieta app che scaricano media da terzi. UE (AltStore PAL): serve notarizzazione Apple + programma sviluppatori, esito per un downloader non documentato. Sideload con Apple ID gratuito: serve un Mac, app da rifirmare ogni 7 giorni. Alternativa gratuita funzionante: a-Shell (App Store, include ffmpeg; yt-dlp installabile, GIGAZINE 2026-06-01) + un Comando Rapido dal menu Condividi |

Scartati: riscrivere tutto in Flutter / Kotlin Multiplatform / BeeWare (nessuna prova che coprano yt-dlp + FFmpeg su tutte le piattaforme; si butterebbero 5.000 righe e 227 test che funzionano). PySide6 su Android (supportato dalla 6.5) e iOS (nuovo in 6.12, ottobre 2026): yt-dlp + FFmpeg dentro non sono dimostrati → da riconsiderare in futuro.
iPhone (deciso dall'utente): guida `docs/iphone.md` per a-Shell + Comando Rapido; nessuna app nostra.
macOS: spec di build e istruzioni pronte, costruzione e prova rimandate a quando ci sarà un Mac.

### Aspetto (approvato in direzione: C + sobrietà di A)
Visual spec: `docs/mockups/full-app/finale.html` + `tokens.md` (da approvare). Desktop: un solo foglio di stile Qt generato dai token (chiaro e scuro, scelto da `QStyleHints.colorScheme()` e aggiornato al cambio di tema), icone SVG monocromatiche in `assets/icons/` ricolorate dal tema, barra laterale a icone con etichette, niente `setStyleSheet` inline nei widget (solo `objectName`/proprietà). Android: Material 3 con gli stessi token e `isSystemInDarkTheme()`.
Glossario: **link** (mai URL/collegamento) · **Scarica** (azione) / **download** (l'elemento in lista) · **Annulla** (ferma un'operazione) · **Rimuovi** (un elemento) · **Svuota** (tutto) · **Riprova** · **Apri** / **Mostra nella cartella** · **Accesso con account** · **Converti** · puntini "…" · niente "!" · tu.

### Struttura (deciso 2026-12-10: un solo linguaggio, Kotlin Multiplatform)
Superata la riga "Piattaforme" sopra per desktop e Android: entrambe le app escono da un unico progetto Kotlin in `kmp/` (Gradle, Compose Multiplatform, moduli `shared` + `desktopApp` + `androidApp`).
| Parte | Codice comune (`commonMain`) | Desktop (`jvmMain`) | Android (`androidMain`) |
|---|---|---|---|
| Interfaccia | tutte le schermate Compose (Scarica, Convertitore, Cronologia), tema chiaro/scuro dai token | finestra, barra laterale, scelta file/cartelle | navigazione in basso, menu Condividi, permessi |
| Motore | interfaccia `Downloader` (analizza, scarica con avanzamento, annulla), scelta formati, coda, traduzione errori, `redactUrl` | yt-dlp ufficiale come processo esterno (`-J`, `--progress-template`, `--newline`), aggiornato con `-U` | youtubedl-android (aggiornato con `updateYoutubeDL`) |
| Conversione | interfaccia `Converter`, costruzione argomenti FFmpeg (porting di `build_ffmpeg_args` con i suoi test) | binario FFmpeg statico (gyan.dev/BtbN, GPL) | FFmpeg incluso in youtubedl-android (spike) |
| Dati | Room 3 KMP: cronologia, impostazioni; schema versionato con migrazioni testate | file in cartella dati utente (stessa di oggi); importazione una tantum di `history.db`/`settings.db` dell'app Python | database dell'app; video in Movies/ via MediaStore |
| Login siti | scelta "Accesso con account" | `--cookies-from-browser` con browser predefinito rilevato; file cookies.txt | file cookies.txt (spike: accesso tramite schermata web interna) |
Regole che si portano dalla versione Python (già pagate con bug veri): nessun lavoro pesante sul thread dell'interfaccia; annullamento che pulisce tutti i file parziali; controllo spazio su disco; niente DRM, playlist e dirette con messaggi chiari; nessun cookie/password nei log; file esistente → chiedere Sostituisci/Tieni entrambi; quarantena per file sospetti (solo desktop).
Test: i casi coperti dai 227 test Python diventano l'elenco dei comportamenti da riprodurre (porting dei test della logica: formati, selettori, nomi file, argomenti FFmpeg, errori, cronologia).
Percorso a piccoli passi: (1) messa in sicurezza dell'app Python (solo reperti gravi); (2) spike che dimostrano i punti rischiosi; (3) nuova app desktop fino alla parità con l'elenco delle funzioni; (4) importazione dati e pensione dell'app Python; (5) Android; (6) pacchetti installabili e guida iPhone.
Reperti dell'app Python che restano validi solo come requisiti della nuova app (non si correggono nel vecchio codice): F-101…F-112, F-118, F-119, F-21…F-23, F-02…F-10 (aspetto), F-24…F-31 (testi), F-201…F-216, F-417, F-418.

Fonti: github.com/yausername/youtubedl-android (release 0.18.0/0.18.1) · github.com/arthenica/ffmpeg-kit (avviso ritiro luglio 2026) · developer.apple.com/forums/thread/765340 (5.2.3) · apple.com/newsroom/2026/08 (regole UE) · gigazine.net 2026-06-01 (a-Shell) · qt.io/blog Qt for Python 6.12 (2026-10-09).

## Net
"Comportamento invariato" qui significa: (a) app Python, fase 9: i 227 test restano verdi con codice di uscita 0 e ogni correzione arriva con il suo test; (b) nuove app: ogni riga di `docs/features.md` (FE-01…FE-65) è riprodotta, tranne i cambi approvati in `docs/decisioni.md` (F-201, F-202, F-205, F-210, tema, aspetto), ed è coperta da un test o da una prova a mano elencata.

Test di caratterizzazione prima di toccare il codice:
- Python (fase 9): migrazione interrotta a metà (ADD COLUMN già fatto, `user_version` 0) → la cronologia resta e si apre (oggi fallisce: il test documenta il difetto e diventa verde con la correzione); DB bloccato da un'altra connessione → non viene spostato; link con `pwd=`/`token=` → in cronologia, nel log e nel messaggio d'errore compare `pwd=***`; Zoom riconosciuto su `us02web.zoom.us`, non su `evilzoom.us`; seconda istanza → esce senza segnare "Interrotto" i download della prima.
- Kotlin (fasi 11-12): porting in `commonTest` dei test della logica Python, caso per caso: `test_video_analyzer.py` (formati, deduplica, DRM, playlist, dirette), `test_ffmpeg_args.py`, `test_files.py` (nomi liberi, `title_budget`), `test_errors.py`, `test_download_queue.py`, `test_url_manager.py`, `test_history_manager.py` (migrazioni). Il runner yt-dlp desktop si prova con un processo finto che stampa JSON e righe di avanzamento registrate (mai rete nei test).
- Dati (fase 13): importazione di un `history.db` Python con `user_version` 0 e 1 e un `settings.db` realistici (generati nei test) → stesse righe, stessi stati, `format_id` preservato; file originali mai modificati (aperti in sola lettura); importazione ripetuta non duplica.

Metriche e comandi:
| Metrica | Soglia | Comando |
|---|---|---|
| Test Python | 227+ verdi, exit 0 | `.venv/Scripts/python -m pytest -q; echo exit=$?` |
| Test Kotlin logica | tutti verdi | `./gradlew :shared:allTests` (in `kmp/`) |
| Build Android | APK debug costruito; dimensione annotata (baseline) | `./gradlew :androidApp:assembleDebug` |
| Avvio desktop | finestra visibile < 2 s su questo PC | `./gradlew :desktopApp:run` cronometrato (prova a mano registrata) |
| Parità | 65/65 righe FE con test o prova a mano | tabella in `docs/features.md`, colonna "Kotlin" |
| Contrasto | tutte le coppie di `tokens.md` ≥ 4.5:1 testo, ≥ 3:1 bordi | test che calcola i rapporti dai token del tema |
| Bersagli | ≥ 32 px desktop, ≥ 48 dp Android | test UI Compose sulle dimensioni minime dei pulsanti |
| Segreti | 0 occorrenze di `pwd=`/`token=` in chiaro nei log dei test | test sul file di log generato |

## Misure finali (2026-12-10)
Confronto con «Misure di partenza» in cima a questo file.
| Misura | Partenza | Finale |
|---|---|---|
| Righe di codice | Python `src/` 5.131 | Python `src/` 5.248 (app legacy, + correzioni fase 9); Kotlin `kmp/**/src/*Main` 5.779 (escluso test) |
| Righe di test | non contate | Kotlin 3.357 (`*Test`) |
| Test | 227 funzioni Python, non eseguite | Python 316 passati, exit 0 · Kotlin `:shared:desktopTest` 244 test in 36 file, 0 falliti, 0 errori, 0 saltati |
| Passi per compito (stima dai flussi progettati, non cronometrati) | scaricare 4-5 · coda 3/video · convertire 6-7 · riaprire 2 · riprovare 4-5 · login 3-4 | scaricare 3 (incolla, Analizza, Scarica) · coda 3 senza attese · convertire 3 · riaprire 2 · riprovare 2 (qualità ricordata, F-210) · login 2 la prima volta, poi 0 (browser ricordato, F-202) |
| Contrasto | 3 coppie sotto soglia (1.93, 2.70, 3.27:1) | tutte le coppie dei token (chiaro e scuro) passano: testo ≥ 4.5:1, bordi/controlli ≥ 3:1 (`ContrastTest`) |
| Bersagli | 26 px | ≥ 48 dp su Android e schede/barra desktop con altezza minima 48 dp; provati nei test di accessibilità (14.4) |
| Accessibilità | 0 nomi accessibili, 0 scorciatoie | nomi per TalkBack e tag di test sui controlli; focus visibile |
| Avvio | non misurato | non misurato nemmeno ora (soglia < 2 s da provare a mano) |
| Installatori | nessuno | MSI 69,1 MB (`dist/`) · APK arm64 81,8 MB · APK armeabi-v7a 75,1 MB (minify spento) |
| Funzioni (`docs/features.md`) | 65 righe FE | 83 righe FE; colonna Kotlin: ~38 «test», 9 «cambiato» (decisione), 4 «rimosso» (decisione), 4 «prova a mano»; il resto elenca i nomi dei test; 1 riga «MANCA» (FE-74, nuova di 12.8) |
