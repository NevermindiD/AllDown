# AllDown

Scarica video da un link, li converte e tiene la cronologia. Funziona su **Windows**, **Linux** e **Android**
con un solo codice ([Kotlin Multiplatform](https://www.jetbrains.com/kotlin-multiplatform/) e Compose).
Il motore di download è [yt-dlp](https://github.com/yt-dlp/yt-dlp); [FFmpeg](https://ffmpeg.org/) unisce e converte.

L'interfaccia è in italiano.

## Cosa fa

- **Analizza prima di scaricare.** Incolli un link e premi «Analizza»: l'app mostra titolo, durata, anteprima e le
  qualità davvero disponibili. Intanto controlla il link: indirizzi camuffati, finti video che sono programmi,
  reti private e altri trucchi vengono fermati o segnalati. Senza analisi non si scarica.
- **Sceglie la qualità** da un menu: migliore automatica, una risoluzione precisa oppure solo audio
  (MP3, M4A, Opus, FLAC…).
- **Opzioni**: sottotitoli nella lingua che scegli, copertina e informazioni nel file, solo un pezzo del video
  (da… a…), limite di velocità.
- **Lista dei download** con quanti scaricarne insieme, annullamento, «Riprova» che riparte da dove si era fermato.
  Se YouTube manda pezzi rovinati, l'app riprova da sola fino a 30 volte.
- **File già presente**: chiede se sostituirlo o tenere entrambi.
- **Controllo del file scaricato**: tipo, intestazione e contenuto devono essere davvero video o audio; un file
  sospetto viene messo da parte (quarantena), non aperto. Non è un antivirus.
- **Convertitore** audio e video (MP3, WAV, AAC, M4A, FLAC, OGG, Opus; MP4, MKV, WebM, AVI, MOV, GIF).
- **Cronologia** di download e conversioni, con Apri, Mostra nella cartella (Condividi sul telefono), Riprova, Converti.
- **Accesso con account** per i contenuti che lo richiedono: dal browser del PC oppure da un file `cookies.txt`.
  L'app ne tiene una copia privata e non scrive mai cookie o password nei registri.
- **Tema chiaro o scuro** che segue quello del sistema.
- **Telefono**: condividi un link da un'altra app verso AllDown e lo analizza da solo; i video finiscono nella
  Galleria (album «AllDown») con la data del giorno in cui li scarichi; i download continuano a schermo spento.

## Installazione

Gli installatori pronti si trovano nella pagina [Releases](https://github.com/NevermindiD/AllDown/releases) di questo progetto, oppure si
costruiscono dal codice (vedi «Sviluppo»).

| Sistema | File | Come |
|---------|------|------|
| Windows 10/11 | `AllDown-<versione>.msi` | Doppio clic. Si installa per il tuo utente, senza password di amministratore. Al primo avvio scarica da solo yt-dlp, FFmpeg e Deno dai siti ufficiali e ne controlla l'integrità. |
| Linux (Debian, Ubuntu…) | `alldown_<versione>_amd64.deb` | `sudo apt install ./alldown_<versione>_amd64.deb`, poi apri AllDown dal menu delle applicazioni. |
| Android 10 o più recente | `AllDown-arm64.apk` (telefoni recenti) oppure `AllDown-armeabi-v7a.apk` (più vecchi) | Apri il file sul telefono e consenti l'installazione. Guida passo per passo: [docs/android.md](docs/android.md). |
| iPhone | — | Non c'è un'app. Una guida con a-Shell e Comandi Rapidi è in [docs/iphone.md](docs/iphone.md) (non ancora provata su un iPhone vero). |
| macOS | — | Preparato ma non provato. |

### Dove stanno i file

| Cosa | Windows | Linux | Android |
|------|---------|-------|---------|
| Video scaricati (predefinito) | `Video\AllDown` | `~/Videos/AllDown` | Galleria, album «AllDown» |
| Cronologia, preferenze, registri, quarantena | `%LOCALAPPDATA%\UniversalVideoDownloader` | `~/.local/share/UniversalVideoDownloader` | spazio privato dell'app |

La cartella dei dati ha ancora il nome precedente dell'app, così chi aggiorna non perde la cronologia.
Su Linux cartella dati e registri sono leggibili solo dal tuo utente.

## Limiti

- **Non tutti i siti si possono scaricare.** Alcuni chiedono l'accesso (usa «Accesso con account»); i contenuti
  protetti da **DRM** vengono segnalati e l'app non prova ad aggirare la protezione.
- Quando un sito cambia, yt-dlp smette di funzionare finché non viene aggiornato: menu ⋮ → «Aggiorna motore di download»
  (l'app lo controlla anche da sola una volta al giorno).
- Usa l'app solo per contenuti che hai il diritto di scaricare.

## Sviluppo

Serve un JDK 21. Tutti i comandi si lanciano dalla cartella `kmp/`:

```bash
./gradlew --no-daemon :shared:desktopTest            # test (nessuna rete: yt-dlp e FFmpeg sono simulati)
./gradlew --no-daemon :desktopApp:packageMsi         # installatore Windows (da Windows)
./gradlew --no-daemon :desktopApp:packageDeb         # pacchetto Linux (da Linux, serve fakeroot)
./gradlew --no-daemon :androidApp:assembleRelease    # APK Android (serve l'Android SDK e una chiave di firma tua)
```

La chiave di firma Android si indica in `kmp/keystore.properties`, che non va mai messo nel progetto.

```text
kmp/
  shared/       logica e schermate comuni (commonMain), parti per PC (desktopMain) e Android (androidMain)
  desktopApp/   avvio dell'app per Windows e Linux, installatori
  androidApp/   app Android (yt-dlp e FFmpeg inclusi tramite youtubedl-android)
docs/           specifica, decisioni, guide Android e iPhone, lista delle modifiche (da-fare.md)
```

Convenzioni: interfaccia e documentazione in italiano, codice in inglese; ogni correzione arriva con il suo test.

## Licenze

AllDown usa programmi di altri autori con licenze proprie: yt-dlp (Unlicense), FFmpeg (GPL), Deno (MIT),
Kotlin e Compose (Apache 2.0), youtubedl-android (GPL-3.0), SQLite (pubblico dominio). Dettagli in
[LICENSES.md](LICENSES.md) e nella finestra «Informazioni» dell'app.
