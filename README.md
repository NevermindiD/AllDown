# Universal Video Downloader

## Nuova versione (Kotlin)

Il programma è stato rifatto da zero, con un solo codice per computer e telefono. Gli installatori pronti sono nella cartella `dist/`:

- **Windows**: `dist/Universal Video Downloader-1.0.0.msi`, doppio clic (si installa per il tuo utente, senza amministratore). Al primo avvio scarica da solo il motore di download.
- **Android**: `dist/UniversalVideoDownloader-arm64.apk` (telefoni recenti) oppure `-armeabi-v7a.apk` (telefoni più vecchi). Istruzioni passo per passo in `docs/android.md`.
- **iPhone**: non c'è un'app; la guida con a-Shell e Comando Rapido è in `docs/iphone.md` (ancora da provare su un iPhone vero).
- **Linux**: pacchetto `.deb` ancora da costruire (serve un PC Linux).

Il resto di questo file descrive la **versione precedente** (Python), che resta nel progetto finché la nuova non la sostituisce del tutto.

---

## Versione precedente (Python)

Applicazione desktop (Windows e Linux) per analizzare un link video, scegliere la qualità e scaricarlo, con un
convertitore audio/video e una cronologia locale. Usa [yt-dlp](https://github.com/yt-dlp/yt-dlp) come motore di
download e [FFmpeg](https://ffmpeg.org/) per unire e convertire i flussi; l'interfaccia è in PySide6 (Qt).

## Cosa fa

- **Analisi del link**: riconosce la piattaforma, mostra titolo, durata, miniatura e i formati realmente disponibili.
  Playlist, dirette e contenuti con DRM vengono segnalati invece di fallire a metà.
- **Scelta della qualità**:
  - *Migliore qualità automatica* (video + audio, file `.mp4`);
  - una voce per ogni risoluzione, con il codec (H.264, VP9, AV1) quando ce n'è più di uno;
  - *Solo audio*: MP3 (serve FFmpeg) oppure il formato originale se FFmpeg manca.
- **Avanzamento fedele**: percentuale complessiva (video e audio separati contano come un solo download), velocità,
  tempo residuo; barra indeterminata quando la dimensione non è nota.
- **Coda di download** con limite di download simultanei (predefinito 2), annullamento per elemento.
- **File già scaricato**: chiede se sostituire o tenere entrambi. Un errore di rete conserva i file parziali e
  «Riprova» dalla cronologia riprende da dove si era fermato.
- **Convertitore** (MP3, WAV, AAC, M4A, FLAC, OGG, Opus; MP4, MKV, WebM, AVI, MOV, GIF) con anteprima del file,
  progresso e annullamento; non sovrascrive mai un file senza chiedere.
- **Cronologia** in SQLite (download e conversioni) con «Apri», «Cartella», «Riprova», «Converti» e stati
  chiari: completato, errore, annullato, interrotto, bloccato.
- **Aggiornamento del motore** dal menu *Strumenti* (yt-dlp si rompe quando i siti cambiano: aggiornalo spesso).
- Le preferenze (cartelle, browser per i cookie, scelte del convertitore) vengono ricordate.

## Installazione e avvio

Serve Python 3.12 o più recente. FFmpeg è incluso tramite `imageio-ffmpeg`, ma se ne hai uno nel `PATH` viene usato quello.

**Windows** — doppio clic su `avvia.bat` (al primo avvio crea `.venv` e installa le dipendenze).

**Linux** — `./avvia.sh` (crea `.venv-linux` la prima volta).

**Runtime JavaScript (YouTube)**: yt-dlp ne usa uno per risolvere le protezioni di YouTube. Il programma cerca
`deno`, poi `node`, `bun`, `quickjs`; il riquadro «JS: …» in alto mostra quale è in uso. Se compare «JS: assente»
installa [deno](https://deno.com) o Node.js, altrimenti YouTube può mostrare pochi formati.

### Dove stanno i dati

| Cosa | Windows | Linux |
|------|---------|-------|
| Download predefiniti | `Video\Universal Video Downloader` | `~/Videos/Universal Video Downloader` |
| Cronologia, preferenze, log, quarantena | `%LOCALAPPDATA%\UniversalVideoDownloader` | `~/.local/share/UniversalVideoDownloader` |

La variabile d'ambiente `UVD_DATA_DIR` sposta tutto in un'altra cartella (utile per una copia portatile).
Il log è in `logs/app.log` (rotazione automatica) e non contiene cookie.

## Limiti e sicurezza

- **Nessun programma scarica da ogni sito.** Alcuni richiedono accesso o verifica dell'età (usa «Sessione browser»:
  i cookie vengono letti in memoria per la richiesta e non salvati), altri usano il **DRM**: in quel caso il
  programma lo segnala e non tenta di aggirarlo.
- **Controlli sul file scaricato**: estensione ammessa, intestazione (niente eseguibili o script camuffati), firma
  coerente con il tipo dichiarato, leggibilità con FFmpeg e, su Windows, scansione di Microsoft Defender. Un file
  sospetto viene spostato nella cartella di quarantena, non cancellato. **Non è un antivirus.**
- **Indirizzi**: sono rifiutati localhost, reti private, forme IP camuffate (`2130706433`) e nomi che risolvono su
  indirizzi privati. I reindirizzamenti non vengono controllati.
- Usa il programma solo per contenuti che hai il diritto di scaricare.

## Struttura

```text
app.py                      punto di ingresso
avvia.bat / avvia.sh        avvio su Windows / Linux
requirements.txt            dipendenze di esecuzione
requirements-dev.txt        + pytest
src/
  config.py                 cartelle per utente (dati, log, download, quarantena)
  logging_setup.py          log su file, gestione delle eccezioni non previste
  core/                     logica, senza interfaccia
    url_manager.py            validazione URL e riconoscimento piattaforma
    video_analyzer.py         metadati e formati (yt-dlp)
    download_manager.py       download, avanzamento, annullamento, pulizia
    download_queue.py         coda con limite di simultanei
    media_processor.py        FFmpeg: metadati, conversioni
    security_guard.py         controlli sul file e quarantena
    errors.py                 messaggi comprensibili e riconoscimento errori di rete
    updater.py                aggiornamento di yt-dlp
    js_runtime.py             ricerca di deno/node/bun
    proc.py                   avvio dei programmi esterni (UTF-8, niente finestre)
  models/video_info.py      VideoFormat, VideoMetadata, DownloadProgress
  storage/                  SQLite: cronologia (con migrazioni), preferenze, recupero
  ui/                       finestra, pannelli (download, coda, convertitore, cronologia), thread di lavoro
  utils/                    formattazione, file, apertura di file e cartelle
tests/                      suite pytest
docs/                       specifica.md (originale), ANALISI.md, PROGRESS.md (piano di correzione)
```

## Sviluppo

```bash
python3 -m venv .venv-linux && .venv-linux/bin/pip install -r requirements-dev.txt
.venv-linux/bin/python -m pytest -q          # Qt in modalità offscreen, nessuna rete, dati in cartelle temporanee
```

(Su Windows: `.venv\Scripts\python.exe -m pytest -q`.) I test non toccano la cronologia né i download veri e non
usano la rete: yt-dlp è sempre simulato e i file multimediali di prova li genera FFmpeg.
Il controllo `echo $?` dopo pytest conta: un crash di Qt può avvenire dopo l'ultimo test verde.

Convenzioni: interfaccia e documentazione in italiano, codice in inglese; nessun lavoro pesante nel thread dell'interfaccia.

Licenze dei componenti: vedi [LICENSES.md](LICENSES.md).
