# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Telefono, «Accedi a un sito…» (fatto il 2026-12-22, su `master`): l'utente deve provare un accesso vero (es. X) e scaricare un post che lo richiede, anche su un altro telefono. Se fallisce: testo di «Mostra dettagli». Difetto noto lasciato: girando il telefono con l'elenco dei siti aperto, l'elenco si richiude.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

### Difetti trovati nelle prove del 2026-12-23 (1.0.14, Linux; nessuno ancora corretto)
Gravi:
- [ ] Convertitore: con «Sostituisci», se poi si annulla o la conversione fallisce, il vecchio file viene cancellato (`ConvertState.finish`, `FfmpegConverter`). Scrivere su un file provvisorio e scambiarlo solo alla fine. Visto dal vivo.
- [ ] Convertitore: premendo «Converti» due volte due conversioni possono scrivere lo stesso file, o esce «Esiste già» sul file ancora in lavorazione; con `z.mp4` e `z.mkv` scelti insieme, «Sostituisci» può sovrascrivere uno degli originali. Test mirato (doppio clic visto anche dal vivo).
- [ ] Prima analisi: se Firefox è installato ma mai aperto, l'app lo sceglie da sola e ogni analisi fallisce («Non trovo i dati di accesso…») finché non si mette «Nessuno». Visto dal vivo.
Medi:
- [ ] Convertitore: tanti file partono tutti insieme (20 file = 20 conversioni contemporanee): serve un limite. Test mirato.
- [ ] Convertitore: premendo «Converti» prima che i file scelti siano stati letti tutti, quelli mancanti vengono ignorati senza avviso. Test mirato.
- [ ] Convertitore: falliscono audio mono in Opus a 320 kbps, mono in OGG a 256/320 kbps, audio 5.1(side) in Opus/WebM (tipico dei film). Provato con l'FFmpeg dell'app.
- [ ] Convertitore: l'errore dice di aprire «Mostra dettagli», che nelle righe del Convertitore non c'è. Visto dal vivo.
- [ ] Download annullato: restano nella cartella la copertina (`.webp`) e i sottotitoli (`isPartialDownload`). Copertina vista dal vivo.
- [ ] Scarica: mentre scende il video la riga dice «Audio» (`phaseLabel` conta da 0, i motori da 1; anche sul telefono). Visto dal vivo.
Piccoli:
- [ ] Anteprima grigia quando il sito manda la copertina in WebP (alcuni video di YouTube), senza traccia nel registro. Visto dal vivo su PC; causa letta nel codice.
- [ ] Messaggi sbagliati se il codice del video contiene «429» («Troppe richieste») o «drm» («protetto da DRM»). Test mirato.
- [ ] Cronologia, «Riprova»: i link con una parte segreta (`token=`, `key=`…) sono salvati oscurati, quindi il nuovo tentativo usa un link rotto. Test sul link, non dal vivo.
- [ ] Convertitore: scegliendo insieme un audio (per primo) e dei video, passa da solo ad «Audio». Test mirato.
- [ ] Link normali con `to=/…`, `link=/…` ecc. scambiati per link di passaggio. Test mirato.
- [ ] «Salva in» vuoto: il download parte lo stesso e finisce in una cartella imprevedibile. Test mirato.
- [ ] Controllo degli indirizzi locali aggirabile con un punto finale (`http://127.0.0.1./`, `http://localhost./`). Test mirato.
- [ ] Registro: se manca il profilo di Firefox vengono scritti i percorsi dei suoi cookie (regola del progetto: mai). Visto dal vivo.
- [ ] Test ballerino: `EngineTest.cancellingTheCollectionKillsTheProcess` (fallito una volta, poi riuscito).

## Progetto pubblico AllDown
Dal 2026-12-11 si lavora direttamente su https://github.com/NevermindiD/AllDown (pubblico). Il vecchio progetto
privato «video-download» resta solo come archivio. Niente dati personali nei file e nei commit.

## Fatte
- 2026-12-23 · Linux: pacchetto `alldown_1.0.14_amd64.deb` provato dall'agente in una copia isolata e pubblicato nella release `v1.0.14`, ora «Latest». La correzione delle faccine del 2026-12-22 non funzionava dal vivo (la finestra di Java taglia i nomi): ora su Linux «Scegli file» e «Usa un file cookies.txt…» usano la finestra `zenity`, già presente in Ubuntu. La correzione è solo nel `.deb`; Windows e telefono non cambiano. Non provati: link TikTok che chiede l'accesso, copertina con estensione strana.
- 2026-12-22 · Release `v1.0.14` su GitHub (pre-release, manca il `.deb`): accesso ai siti dentro l'app sul telefono, GIF più belle con stima del peso giusta, «Mostra nella cartella» che evidenzia il file su Windows, faccine nei nomi su Linux, guida sui cookie. Provata in automatico su PC (copia isolata: GIF prevista 965 KB / vera 738 KB, file evidenziato da Convertitore e Cronologia) e sul telefono (verticale e orizzontale).
- 2026-12-22 · Telefono: accesso ai siti dentro l'app. In «Accesso con account» il pulsante «Accedi a un sito…» (X, Instagram, TikTok, Facebook, Reddit; YouTube no, Google lo blocca) apre la pagina del sito; dopo l'accesso, «Fatto» salva l'accesso in una copia privata e la sezione dice «Accesso fatto nell'app»; «Rimuovi» lo cancella. «Fatto» senza un accesso vero dice «Nessun accesso trovato…». Provato sul telefono in verticale e orizzontale (pagine dei 5 siti, Indietro, rotazione, barra di caricamento, Analizza); manca la prova con un accesso vero.
- 2026-12-22 · PC Windows: «Mostra nella cartella» ora evidenzia il file (Scarica, Convertitore, Cronologia), anche con spazi, simboli ed emoji nel nome. Provato dall'utente con «Prova AllDown ♡ 😀.mp3». Arriva con la prossima versione.
- 2026-12-22 · GIF più belle: colori presi dal video stesso (tavolozza calcolata), 10 fotogrammi al secondo. Peso simile a prima per la maggior parte dei video, fino a 2-3 volte di più per i video sgranati (scelta dell'utente). Stima del peso rifatta: ora sbaglia al massimo del 40% circa (prima anche di 25 volte). Provato sul telefono in verticale e orizzontale: previsti 1,2 MB, veri 854 KB.
- 2026-12-22 · Linux, Convertitore: i nomi con faccine scelti con «Scegli file» (e il file dei cookie) vengono ricostruiti. Con test; da provare dal vivo su Linux.
- 2026-12-22 · Guida sui cookie per gli utenti: `docs/guida-cookie.md`.
- 2026-12-19 · Linux: pacchetto `alldown_1.0.13_amd64.deb` installato dall'utente, provato dall'agente in una copia isolata e pubblicato nella release `v1.0.13`, ora «Latest». Prove di `docs/linux-release.md` riuscite, tranne quella del link TikTok che chiede l'accesso (non fatta: mancava un link di prova).
- 2026-12-19 · Release `v1.0.13` su GitHub (pre-release, manca il `.deb`): download che si fermavano per la copertina in formato strano ora riprovano senza copertina, con avviso nella riga. Installata e provata dall'utente sul PC; provata in automatico su PC (copia isolata) e telefono (verticale e orizzontale).
- 2026-12-19 · Download: se un sito manda una copertina con un nome di file strano (es. «…jpg.v1626879180»), il download non si blocca più: l'app riprova da sola senza la copertina e sulla riga scrive «Scaricato senza copertina: il sito la manda in un formato non sicuro.». Se fallisce di nuovo, il messaggio spiega che il sito manda un file con un'estensione strana e suggerisce un'altra qualità. PC e telefono.
- 2026-12-20 · Release `v1.0.12` su GitHub (pre-release, manca il `.deb`): tutte le correzioni del 2026-12-19 più il Convertitore che salva nella cartella dei download con «Mostra nella cartella». Installata e provata dall'utente sul PC; sul telefono installata. La 1.0.11 non è stata pubblicata (assorbita dalla 1.0.12).
- 2026-12-20 · PC, Convertitore: i file convertiti (GIF comprese) ora finiscono nella stessa cartella dei download (quella di Scarica, di solito Video/AllDown) invece che accanto al file originale; la cartella scelta con «Sfoglia» vale ancora e viene ricordata, e sotto «Salva in» si vede dove vanno. Sulle righe «Convertito» c'è il nuovo pulsante «Mostra nella cartella» (sul telefono «Condividi»). Il telefono non cambia. Da provare dal vivo.
- 2026-12-20 · PC, Convertitore: controllato, la finestra per scegliere i file è già quella di Windows (stile classico, più file insieme) come nel resto dell'app; nella prova automatica era stata scambiata per quella di Java. Resta di Java solo la scelta di una cartella, come deciso.
- 2026-12-19 · Le GIF convertite sul telefono ora vanno nella cartella Immagini (Immagini/AllDown) e si aprono come immagini, non più come video. Da provare dal vivo con una GIF corta e una lunga.
- 2026-12-19 · Telefono: il nome del file scaricato ora si legge da un file e non dal testo di yt-dlp, come sul PC (titoli con simboli ed emoji); se il file non si trova compare il messaggio chiaro con i dettagli, e «Mostra dettagli» non resta più vuoto (anche nel convertitore). Da provare dal vivo, in verticale e in orizzontale.
- 2026-12-19 · Registro: quando un'analisi (o il caricamento di una pagina di playlist) fallisce, il motivo viene scritto nel registro su una riga, ripulito da cookie e dati personali. PC e telefono. Da provare dal vivo.
- 2026-12-19 · Telefono, Cronologia: ogni riga ora ha il titolo (al massimo due righe), poi sito e data, poi lo stato su una riga sola («Completato» non va più a capo) e i pulsanti sotto, tutti grandi almeno 48. Vale in verticale e in orizzontale; il PC non cambia. Da provare dal vivo sul telefono.
- 2026-12-19 · Telegram, post non visibili dal web: quando yt-dlp dice che Telegram non ha restituito nulla, l'app mostra «Telegram non mostra questo post fuori dalla sua app: aprilo in Telegram.» (anche se yt-dlp esce senza errore ma senza dati). Da provare dal vivo sul telefono e sul PC con un link di quel tipo.
- 2026-12-19 · Link «di passaggio» (quelli con `…/out?url=…`): Analizza ora riconosce l'indirizzo vero del video, toglie le code di tracciamento e fa i controlli di sicurezza su quello, mostrando «Link di passaggio: analizzo l'indirizzo vero del video.». Il nome del file non contiene più simboli vietati (come `?`), su PC e telefono, e se il nome non va bene esce un messaggio chiaro. Da provare dal vivo con il link che prima falliva.
- 2026-12-19 · Convertitore: appena scegli i file, l'app guarda se hanno video e audio, la durata e il formato, e adatta da sola le scelte: niente Video/GIF per un file solo audio, niente Audio per un video muto, avviso per GIF più lunghe di 60 secondi, avviso se il file è già nel formato scelto; con più file, quelli che non c'entrano vengono saltati con il motivo invece di risultare falliti. Il peso previsto delle GIF non conta più l'audio. Da provare dal vivo su PC e telefono.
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
