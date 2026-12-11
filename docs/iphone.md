# Scaricare video su iPhone (senza la nostra app)

Apple non permette sull'App Store le app che scaricano video (regola 5.2.3), quindi su iPhone non c'è una nostra app.
Ma si può fare lo stesso con un'app gratuita, **a-Shell**, e un **Comando rapido** (l'app "Comandi" di Apple) che compare nel tasto Condividi.

> Un **comando** è una riga di testo che dice al telefono cosa fare. Basta copiarla e incollarla: non serve capirla.
> Stato di verifica: i passaggi segnati con (*) non sono stati provati su un iPhone vero né trovati in una fonte ufficiale. Vedi "Fonti" in fondo.

## 1) Cosa serve
- Un iPhone con iOS recente e l'app **Comandi** (già presente di serie).
- Circa 5 minuti, una connessione internet e circa 3 GB liberi (a-Shell pesa 2,3 GB).
- Nessun costo: a-Shell è gratis.

## 2) Installare a-Shell
1. Apri **App Store** e tocca **Cerca**.
2. Scrivi `a-Shell` e scegli quella con l'icona nera, sviluppatore Nicolas Holzschuch (non "a-Shell mini").
3. Tocca **Ottieni** (o l'icona della nuvola) e conferma con Face ID.
4. Apri l'app: vedi una schermata nera con un cursore. È normale: è il posto dove si scrivono i comandi.

## 3) Prima configurazione (una volta sola)
1. Apri a-Shell.
2. Qui sotto trovi il comando: copialo da questa pagina (tieni premuto sul testo, **Copia**).

```
pip install --upgrade yt-dlp
```

3. In a-Shell tieni premuto il dito sulla riga in basso, tocca **Incolla**, poi premi **Invio**.
4. Aspetta qualche secondo: scorrono delle righe e alla fine ricompare il cursore. Se leggi "Successfully installed yt-dlp", è fatto.
5. Prova: scrivi `ffmpeg -version` e premi Invio. Se compaiono righe con la versione, il programma che prepara i video è presente (a-Shell lo include).

## 4) Creare il Comando rapido "Scarica video"
Apri l'app **Comandi** e tocca **+** (in alto a destra). I nomi italiani delle azioni possono cambiare un po' tra versioni di iOS: cerca quelli "simili a" scritti qui. (*)

1. Tocca il nome in alto, scegli **Rinomina** e scrivi `Scarica video`.
2. Tocca **i** (Dettagli) e attiva **Mostra nel foglio di condivisione**. In "Tipi accettati" lascia solo **URL** (e **Testo** se c'è).
3. Aggiungi l'azione **Esegui comando** (nome simile a; è quella con l'icona di a-Shell, "Execute Command" in inglese). (*)
4. Nel campo del comando incolla questa riga, poi tocca dopo `yt-dlp` e inserisci la variabile **Input del comando rapido** al posto di `LINK` (tocca la variabile se serve metterla tra virgolette):

```
yt-dlp -f "bv*[ext=mp4][vcodec^=avc1]+ba[ext=m4a]/b[ext=mp4]/b" --merge-output-format mp4 --force-overwrites -o "~/Documents/video.mp4" "LINK"
```

5. Aggiungi l'azione **Ottieni file** (nome simile a "Ottieni file dalla cartella"): scegli la cartella **a-Shell** e il file `video.mp4`. (*)
6. Aggiungi l'azione **Salva nell'album fotografico** (nome simile a "Salva in Foto").
7. Tocca **Fine**.

**Solo musica (facoltativo):** duplica il comando rapido, chiamalo `Scarica audio` e usa questa riga al posto della precedente. Il file `audio.m4a` finisce nell'app **File**, non in Foto (Foto non salva solo audio): al posto dei punti 5-6 usa **Salva file**.

```
yt-dlp -x --audio-format m4a --force-overwrites -o "~/Documents/audio.%(ext)s" "LINK"
```

## 5) Usarlo
1. In YouTube (o Safari) apri il video che vuoi, tocca **Condividi**.
2. Scorri le azioni e tocca **Scarica video** (se non lo vedi: **Modifica azioni** in fondo e aggiungilo).
3. La prima volta iOS chiede di far aprire a-Shell e di dare il permesso: tocca **Consenti**.
4. Aspetta: si apre a-Shell per un momento, poi torna indietro. Il tempo dipende dalla lunghezza del video.
5. Apri **Foto**: il video è in cima alla Libreria. Una copia resta in **File › Sul mio iPhone › a-Shell** (cancellala quando non serve, occupa spazio).

## 6) Tenere aggiornato il motore
I siti cambiano spesso: una volta al mese apri a-Shell, incolla questo comando e premi Invio.

```
pip install --upgrade yt-dlp
```

## 7) Se qualcosa non va
- **"ERROR: Unsupported URL"**: il link non è una pagina video (per esempio la home del sito o un link accorciato). Apri il video, poi Condividi di nuovo. Se il sito è supportato ma fallisce, aggiorna come al punto 6.
- **Video privato o "Sign in to confirm"**: il programma non può vedere video privati, a pagamento o riservati agli iscritti. Non c'è rimedio.
- **Foto rifiuta il file o è un `.webm`**: Foto accetta MP4 con video H.264 (o HEVC) e audio AAC, non il formato WebM. La riga del punto 4 chiede già il tipo giusto; se compare comunque un `.webm`, aggiorna (punto 6) e riprova. (*)
- **Spazio finito** o errore a metà: cancella i vecchi file da **File › Sul mio iPhone › a-Shell** e libera spazio sul telefono.
- **Instagram, TikTok privati e simili che chiedono l'accesso**: non è coperto da questa guida.

## 8) Avvertenze
- Scarica solo ciò che hai il diritto di scaricare (tuo, libero da diritti o con permesso). Le regole dei siti e il diritto d'autore valgono anche per l'uso personale.
- I contenuti protetti (DRM, per esempio Netflix o Prime Video) non si possono scaricare e questa guida non serve ad aggirarli.
- Questa guida usa app e funzioni di terzi: Apple o gli sviluppatori possono cambiarle.

## Fonti (consultate il 2026-12-10)
- App Store, a-Shell: https://apps.apple.com/us/app/a-shell/id1473805438 (gratis, 2,3 GB, versione 2.4.0; note di versione citano ffmpeg e il controllo da Comandi).
- Sito di a-Shell: https://holzschu.github.io/a-Shell_iOS/ ("compatibile con Apple Shortcuts"; "pip install" per pacchetti Python semplici).
- Guida della comunità, Instructables: https://www.instructables.com/Download-YouTube-Videos-or-Extract-MP3s-on-IPhone- (azione "Execute Command" disponibile dopo l'installazione di a-Shell; `pip install --upgrade yt-dlp`).
- Apple, HEVC e H.264: https://support.apple.com/116944
