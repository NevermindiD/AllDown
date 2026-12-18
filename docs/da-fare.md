# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Linux: pacchetto `alldown_1.0.9_amd64.deb` da preparare sul computer Linux e aggiungere alla release `v1.0.9` (poi segnarla «Latest»). Istruzioni: `docs/linux-release.md`.
- [ ] Convertitore: il messaggio «FFmpeg non è installato» resta anche quando il motore finisce di installarsi (sparisce solo scegliendo un file). Visto nella prova automatica su Windows con una copia nuova. Va aggiornato appena l'installazione finisce.
- [ ] Convertitore: «Peso previsto» (e «Tempo previsto») anche per la conversione in GIF; oggi `estimateConvertBytes` in `ConvertState.kt` restituisce null per `gif`. La GIF esce a 12 fotogrammi al secondo, larga 480 px (`buildFfmpegArgs` in `core/Ffmpeg.kt`): stimare da durata × fotogrammi × dimensione del fotogramma, poi tarare con una conversione vera. Chiesto dall'utente il 2026-12-18.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

## Progetto pubblico AllDown
Dal 2026-12-11 si lavora direttamente su https://github.com/NevermindiD/AllDown (pubblico). Il vecchio progetto
privato «video-download» resta solo come archivio. Niente dati personali nei file e nei commit.

## Fatte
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
