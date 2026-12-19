# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Telefono, Cronologia: righe strette, la parola «Completato» va a capo («Completat/o») e i titoli vanno su più righe (visto nelle prove del 2026-12-18, verticale). Da sistemare l'impaginazione delle righe sul telefono, in verticale e orizzontale.
- [ ] GIF convertite che non si aprono: «impossibile riprodurre il video» (segnalato dall'utente il 2026-12-18). Su Linux una GIF da un video di 5 minuti (48 MB) si crea e si apre bene. Causa trovata nel codice (da confermare con la prova sul telefono), vale per qualsiasi durata: `galleryTarget` (`core/Gallery.kt`) non conosce `gif` e la dichiara `video/mp4`, e `MediaStorage.publish` la salva tra i video; la Galleria prova quindi a riprodurla come video. Da fare: `image/gif` nella raccolta Immagini (`Pictures/AllDown`), anche in `galleryNames`; test su `galleryTarget`; prova sul telefono con GIF corta e lunga. L'utente conferma: succede sul telefono. Da fare nella prossima versione (1.0.11), insieme ai controlli preliminari del Convertitore.
- [ ] Convertitore, controlli preliminari (richiesta dell'utente, 2026-12-18): appena si sceglie un file, l'app ne controlla durata e formato di partenza e aggiorna da sola le scelte possibili, lasciando o proponendo solo le conversioni che per quel file hanno senso (es. niente GIF, o GIF con avviso, se il video è troppo lungo) e previsioni attendibili. Parole dell'utente: «fammi dei controlli, vedi in base alla lunghezza del video, al formato di partenza, e poi vedi tutte le possibilità che ci può avere, quindi aggiorni automaticamente in base a quello che carichi».
- [ ] PC, piccoli difetti visti nelle prove Linux della 1.0.10 (2026-12-18):
  - Convertitore, GIF con un audio e un video insieme: il peso previsto conta anche l'audio, che poi viene saltato.
- [ ] Nome del file finito letto da un file e non dal messaggio di yt-dlp, su TUTTE le piattaforme (richiesta dell'utente, 2026-12-19). PC (Windows e Linux) fatto il 2026-12-19. Manca il telefono: `AndroidVideoEngine.kt` usa ancora `--print after_move:filepath` letto dallo stdout; passare a `--print-to-file` come `YtDlpEngine.download` (`readFinalPath`), con test e prova sul telefono con un titolo che contiene simboli o emoji (verticale e orizzontale). Controllare anche che nessun altro punto ricavi un percorso dallo stdout. Sul telefono anche «Mostra dettagli» può restare vuoto: passare il codice di uscita a `translateError(raw, exitCode)` in `AndroidVideoEngine.kt` e `AndroidMediaConverter.kt` (sul PC fatto il 2026-12-19).
- [ ] Link «di passaggio» (redirect) che falliscono: provato dall'utente il 2026-12-19 (PC Windows 1.0.10) con un link `…/fh/out?url=%2Fvideos%2F…&utm_…` di un sito per adulti; download fallito dopo 3 s, nessun file. yt-dlp prende come id del video tutto il pezzo finale del link, coda di tracciamento compresa (`nome-video?utm_content=…&wtp=…`), e l'app lo mette nel nome del file (`"$title [${videoId}]"` in `YtDlpEngine.download`): il `?` non è ammesso da Windows. Causa quasi certa, non confermata (il testo dell'errore non viene salvato). Con il link diretto `…/videos/…` lo stesso sito funziona. Tre cose da fare, con test:
  1. pulire anche l'id del video nel nome del file (caratteri vietati, coda dopo `?`), come già si fa per il titolo; vale per PC e telefono;
  2. Analizza: riconoscere i link di passaggio, estrarre l'indirizzo vero che contengono e controllare/analizzare quello (l'analisi è un controllo di sicurezza: rafforzarla, mai saltarla);
  3. messaggio chiaro quando il nome del file non è valido (oggi esce quello generico).
- [ ] Registro: quando un'analisi fallisce, salvare il motivo (testo di yt-dlp, ripulito con `redactText`: niente cookie né dati personali) nel registro `uvd.0.log`; oggi c'è solo la riga «analyze …» e per capire cosa è andato storto bisogna rifare l'analisi a mano (richiesta dell'utente, 2026-12-19). PC e telefono, con test.
- [ ] Telegram, post non visibili dal web: provato dall'utente il 2026-12-19 con un link `t.me/<canale>/<n>` di un canale che Telegram nasconde fuori dalla sua app (la pagina `?embed=1` dice «This channel can't be displayed because it was used to spread pornographic content»). yt-dlp scrive solo «Extractor telegram:embed returned nothing» e l'app mostra il messaggio generico. Da fare: messaggio chiaro, es. «Telegram non mostra questo post fuori dalla sua app: aprilo in Telegram» (riconoscere «telegram» + «returned nothing»). Con test; vale per PC e telefono.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

## Progetto pubblico AllDown
Dal 2026-12-11 si lavora direttamente su https://github.com/NevermindiD/AllDown (pubblico). Il vecchio progetto
privato «video-download» resta solo come archivio. Niente dati personali nei file e nei commit.

## Fatte
- 2026-12-19 · PC: le schede (Scarica/Convertitore/Cronologia) ora si illuminano col mouse seguendo la loro forma arrotondata, e il bordo azzurro della tastiera non taglia più «Cronologia». Da provare dal vivo.
- 2026-12-19 · PC: finito un download, il titolo resta leggibile: i pulsanti vanno sotto il titolo invece che accanto. Da provare dal vivo.
- 2026-12-19 · «Migliore Qualità (Automatica)»: il peso previsto ora segue la stessa scelta del programma di scaricamento (stessa risoluzione e codec), così non sovrastima più. Da provare dal vivo con il video di prova da 31 s.
- 2026-12-19 · Linux: «Mostra nella cartella» prova prima a selezionare il file nel gestore dei file, poi apre la cartella; se non riesce, la riga lo dice. Da provare dal vivo su Linux.
- 2026-12-19 · Scarica, «Controlli di sicurezza»: un secondo clic (o Invio/Spazio) sul titolo richiude la tendina; vale anche sul telefono. Da provare dal vivo.
- 2026-12-19 · Download con sottotitoli: se YouTube blocca solo i sottotitoli, l'app rilancia da sola lo stesso download senza sottotitoli e scrive nella riga «Scaricato senza sottotitoli: YouTube li ha bloccati, riprova più tardi se ti servono». Con test; prova dal vivo non fatta.
- 2026-12-19 · Errore 429 («troppe richieste»): ora l'app aspetta 30 secondi, poi 1 minuto, poi 2 minuti prima di riprovare, e lo scrive nella riga («YouTube chiede di rallentare: riprovo tra 30 secondi»; per altri siti «Il sito chiede di rallentare…»). Annulla funziona anche durante l'attesa. Gli altri errori restano come prima. Con test; prova dal vivo non fatta.
- 2026-12-19 · Messaggio chiaro quando un sito (es. TikTok) mostra il video solo a chi ha fatto l'accesso: «Non posso analizzare questo video: il sito lo mostra solo a chi ha fatto l'accesso…», con cosa fare in Firefox. Prima usciva «Qualcosa è andato storto». Vale per PC e telefono; arriva con la prossima versione.
- 2026-12-19 · PC: «Mostra dettagli» non è mai vuoto. Se il download finisce ma l'app non trova il file, la riga lo dice e i dettagli mostrano il nome ricevuto e la cartella. Arriva con la prossima versione.
- 2026-12-19 · PC: un download con simboli o emoji nel titolo (es. «♡», visto con un video di X) finiva bene ma l'app diceva «Qualcosa è andato storto» e riprovava, creando copie. Ora il nome del file arriva esatto. Arriva con la prossima versione.
- 2026-12-18 · Linux: pacchetto `alldown_1.0.10_amd64.deb` provato dall'agente in una copia isolata (tutte le prove di `docs/linux-release.md` ok) e pubblicato nella release `v1.0.10`, ora «Latest».
- 2026-12-18 · Versione 1.0.10 (sostituisce la pre-release 1.0.9): con un risultato sullo schermo, un link copiato chiede «usarlo al posto di questo video?» (scelta dell'utente); «Peso previsto» anche per le GIF (tarato su due conversioni vere); l'avviso «FFmpeg non è installato» sparisce da solo appena il motore è pronto.
- 2026-12-18 · Release `v1.0.9` (pre-release, manca il `.deb`): bordo azzurro delle schede solo con la tastiera; finestra di Windows/Linux per scegliere i file (su Windows è lo stile classico: scelto dall'utente); «Incolla da solo i link copiati» attivabile subito e incolla da sola senza analizzare; secondo clic sull'icona riporta davanti la finestra; «In lista: …» e peso vero anche su PC. Provata in automatico su Windows (copia isolata) e sul telefono in verticale e orizzontale.
- 2026-12-18 · Release `v1.0.7` completa: `.msi` (stesso codice del `.deb`) e `.apk` con due correzioni solo per il telefono: in orizzontale «Scarica» mostra subito «In lista: …» (prima si rischiava il doppio download) e la riga del download mostra il peso vero (il reel non lo mostrava; l'MP3 da 646 KB era giusto, era la Galleria a dire 447 KB). Provato su PC dall'utente e sul telefono in verticale e orizzontale.
- 2026-12-18 · Linux: pacchetto `alldown_1.0.7_amd64.deb` provato dall'utente e pubblicato nella release `v1.0.7` (pre-release finché non arrivano Windows e telefono).
- 2026-12-18 · Scarica: per i reel Instagram ora si vede il peso di ogni qualità (l'app lo chiede al server, perché Instagram non lo manda). Nella 1.0.7.
- 2026-12-18 · Convertitore: con più file scelti insieme (per esempio un audio e un video) il tipo «Video» restava grigio se il primo era un audio. Corretto nella 1.0.6.
- 2026-12-18 · Linux: pacchetto `alldown_1.0.6_amd64.deb` provato dall'utente e pubblicato nella release `v1.0.6`.
- 2026-12-18 · Release `v1.0.5` su GitHub con l'installatore Windows e i due `.apk` (manca il `.deb`).
- 2026-12-18 · I file della vecchia cartella «Universal Video Downloader» passano da soli in «AllDown» (PC: file e cronologia; telefono: album AllDown e Music/AllDown). Provato sul telefono: 6 file spostati.
- 2026-12-18 · PC: Convertitore nuovo provato dall'utente con la 1.0.4 (poi rinominata 1.0.5): tutto ok.
- 2026-12-18 · Stima del tempo («Tempo previsto») in Scarica e nel Convertitore: l'app impara la velocità dai download e dalle conversioni già fatti. Con «Togli l'audio» il peso previsto cala. Stima del peso dei video convertiti rifatta (prima prevedeva 9 MB per un file di 26 MB). «Annulla» su una conversione non mostra più un errore. Provato sul telefono in verticale e orizzontale.
- 2026-12-18 · Telefono: «Converti» due volte di fila sugli stessi file funziona; tendina della velocità e parte bassa di Scarica a posto anche in orizzontale.
- 2026-12-17 · Convertitore (PC e telefono): più file insieme con le stesse impostazioni e «Togli l'audio» in «Altre opzioni». Provato sul telefono in verticale e orizzontale.
- 2026-12-17 · Stima del peso («circa … MB») prima di scaricare e di convertire. Provata sul telefono: download +5%, MP3 +0.4%.
- 2026-12-17 · Opzioni di download: il limite di velocità è una tendina (di base «Nessun limite»).
- 2026-12-17 · Telefono: il Convertitore ora legge il file scelto dal selettore (prima diceva «non riesco a leggere il file») e «Apri» apre il file convertito nella Galleria. Provato dall'utente.
- 2026-12-11 · Release `v1.0.3` su GitHub con gli installatori per Windows, Linux e Android.
- 2026-12-11 · Linux: pacchetto `alldown_1.0.3_amd64.deb`, installato e provato dall'utente: tutto ok.
- 2026-12-11 · README di GitHub riscritto per AllDown (Windows, Linux, Android).
- 2026-12-11 · Ritirata l'app Python vecchia (resta nella storia del progetto).
- 2026-12-11 · Telefono: i video non portano più dentro la data di pubblicazione su YouTube (la Galleria li metteva sotto quell'anno): ora finiscono sotto il giorno del download. Vale anche per i video scaricati sul PC; l'audio tiene l'anno.
- 2026-12-11 · Telefono: «Sostituisci / Tieni entrambi / Annulla» su una riga.
- 2026-12-11 · Telefono: i download riprovano fino a 30 volte con pause, come sul PC.
- 2026-12-11 · Installatori col nome AllDown: `AllDown-1.0.3.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk` (il `.deb` Linux resta 1.0.2 finché non si rifà da Linux).
