# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Windows e telefono: installatori della 1.0.7 (Convertitore con più file, peso dei reel Instagram) da preparare sul PC Windows e aggiungere alla release `v1.0.7`. Istruzioni: `docs/windows-release.md`.
- [ ] Telefono: nella riga del download, un MP3 scaricato risulta più pesante del file vero (646 KB invece di 447 KB). Capire perché.
- [ ] PC (Linux, 1.0.6): il selettore tra Scarica, Convertitore e Cronologia è «buggato» (segnalato dall'utente il 2026-12-18, dettagli da chiedere: clic, aspetto o quando succede). Nessun errore nel registro.
- [ ] PC: per scegliere i file (Convertitore, file dei cookie) usare la finestra normale del sistema (Windows/Linux) invece di quella di Java: `java.awt.FileDialog` al posto di `JFileChooser` in `DesktopConvertHost` e `DesktopDownloadHost`. Per le cartelle Java non ha la finestra di sistema: resta `JFileChooser`, ma con l'aspetto del sistema. Telefono già a posto.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

## Progetto pubblico AllDown
Dal 2026-12-11 si lavora direttamente su https://github.com/NevermindiD/AllDown (pubblico). Il vecchio progetto
privato «video-download» resta solo come archivio. Niente dati personali nei file e nei commit.

## Fatte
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
