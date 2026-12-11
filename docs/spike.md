# Spike (esperimenti prima del codice Kotlin)

## 10.2 Desktop: yt-dlp e FFmpeg

Eseguito il 2026-12-10 su Windows 11 (Git Bash). Binari e output in una cartella temporanea fuori dal progetto.

**Versioni**: yt-dlp.exe `2026.12.06` (SHA-256 verificato con `SHA2-256SUMS` della release: `ac8abef2...792df5`, coincide);
FFmpeg `9.1-essentials_build-www.gyan.dev` (zip 119 MB, SHA-256 `b9bbbb3a...58fd` uguale a quello pubblicato in `ffmpeg-release-essentials.zip.sha256`; contiene `ffmpeg.exe`, `ffprobe.exe`, `ffplay.exe`);
Node.js gia' installato sul PC (usato come runtime JS). Video di prova: Big Buck Bunny 60fps 4K (Blender Foundation, licenza Creative Commons Attribution, `aqz-KE-bpKQ`, 634 s), scaricato solo in 144p (formato 160 + audio 139, 8,6 MB).

### a. Analisi: `yt-dlp -J`
```
yt-dlp.exe -J --no-playlist https://www.youtube.com/watch?v=aqz-KE-bpKQ   (stdout = JSON, 650 KB)
formats: 635 voci; chiavi di ogni formato: format_id, ext, vcodec, acodec, height, width, fps, tbr, abr, vbr,
  filesize_approx, protocol, url, format_note, resolution ... (filesize solo su alcuni, es. 160: 4541422)
has_drm: false oppure null (le storyboard "sb*" hanno vcodec=none e acodec=none, height 27-180)
Senza runtime JS (stderr, exit 0): WARNING: [youtube] No supported JavaScript runtime could be found. Only deno is
  enabled by default; to use another runtime add  --js-runtimes RUNTIME[:PATH] ... some formats may be missing.
```
Con `--js-runtimes node` l'avviso scompare. Senza runtime l'estrazione funziona ancora ma dichiara formati mancanti.
Altre chiavi utili del JSON di livello alto: `title`, `duration`, `license`, `id`.
**Conclusione**: l'app legge `formats[]` e deve scartare le voci con `vcodec=none` e `acodec=none` (storyboard/mhtml); `filesize` puo' mancare, usare `filesize_approx` e poi "sconosciuta"; `has_drm` puo' essere `null` (trattare solo `true` come bloccato). Per YouTube l'app deve rilevare un runtime (`deno` nel PATH o `node`) e passare `--js-runtimes node` (o `deno`); se non c'e', mostrare un avviso "alcuni formati potrebbero mancare" e proseguire. Lo stderr e' separato dal JSON: leggere stdout come JSON, stderr come log/avvisi.

### b. Download video+audio con unione
```
yt-dlp.exe --js-runtimes node --no-playlist --ffmpeg-location <dir_ffmpeg> -f "160+139" --newline --progress \
  --progress-template "download:%(progress._percent_str)s|%(progress._speed_str)s|%(progress._eta_str)s" \
  --print after_move:filepath -o "out2/%(title).40s [%(id)s].%(ext)s" <url>
stdout (28 righe):   0.0%| 184.28KiB/s|00:24
                     1.7%|   4.64MiB/s|00:00
                   100.0%|3.27MiB/s|NA            (i due file, video poi audio, danno due serie 0->100%)
                   C:\...\out2\Big Buck Bunny 60fps 4K - Official Blend [aqz-KE-bpKQ].mp4     <- ultima riga = percorso finale
stderr: WARNING: Unknown codec iamf.001.001.Opus   (innocuo)
```
Note osservate: (1) con `--print` yt-dlp diventa silenzioso e **non stampa piu' l'avanzamento** se manca `--progress`; (2) la parte `download:` del template non compare nell'output; (3) percentuali con spazi iniziali e `NA` finale per l'ETA: fare `trim()` e gestire `NA`; (4) nessun `ffmpeg` nel PATH, l'unione e' riuscita (file .mp4 unico, originali cancellati) quindi ha usato `--ffmpeg-location`; (5) con `bestaudio[ext=m4a]` il file e' uscito da 35 MB (audio piu' pesante di 139): il selettore va costruito dall'app in base ai formati letti con `-J`, non lasciato a `bestaudio`.
**Conclusione**: lanciare con `--ffmpeg-location <cartella>`, `--newline`, `--progress`, il template sopra e `--print after_move:filepath`; leggere stdout riga per riga: le righe `N%|vel|eta` sono avanzamento (due serie per video+audio: mostrare fase 1/2), l'ultima riga che e' un percorso esistente e' il file finale. Mai impostare `-o` senza `%(id)s` e con titolo limitato (`%(title).40s`).

### c. Annullamento
```
yt-dlp.exe ... -f "134+139" --limit-rate 1M ...   poi dopo 6 s: kill del solo processo padre (come destroyForcibly)
-> il padre muore (exit 1) ma resta UN secondo yt-dlp.exe (il bootloader PyInstaller lancia un processo figlio):
   il figlio continua a scaricare, finisce l'unione e il file completo compare comunque.
Kill dell'intero albero (2 processi yt-dlp.exe) dopo 6 s: nessun processo residuo.
File rimasti: "<titolo> [id].f134.mp4.part"   (solo questo; nessun .ytdl in questo caso)
```
(`taskkill /T /F` non ha potuto essere usato: l'ambiente di sviluppo lo blocca; l'effetto di "uccidi tutto l'albero" e' stato provato terminando entrambi i processi `yt-dlp.exe`.)
**Conclusione**: in Kotlin l'annullamento deve fare `process.descendants().forEach { it.destroyForcibly() }` e poi `process.destroyForcibly()` (un semplice `destroyForcibly()` lascia un orfano che continua a scaricare). Poi pulizia: cancellare nella cartella di destinazione solo i file che iniziano con il prefisso `<titolo> [<id>]` e finiscono con `.part`, `.ytdl`, `.temp`, oppure sono `*.f<digits>.<ext>` (formati separati non uniti) e `*.part-Frag*`; mai toccare altri file. Aspettare `waitFor()` dopo il kill prima di cancellare (Windows blocca file ancora aperti).

### d. Aggiornamento `yt-dlp -U`
```
yt-dlp.exe -U            (gia' ultima)  ->  Latest version: stable@2026.12.06 ...  yt-dlp is up to date
yt-dlp.exe --update-to stable@2026.10.26  ->  Updated yt-dlp to stable@2026.10.26   (--version = 2026.10.26)
yt-dlp.exe -U            ->  Updating to stable@2026.12.06 ...  Updated yt-dlp to stable@2026.12.06
cartella dopo: yt-dlp.exe  yt-dlp.exe.old
```
Prova fatta su una copia in cartella scrivibile dall'utente. Si sostituisce da solo (Windows permette di rinominare l'exe in uso in `.old`); la copia resta funzionante. Nota: `--update-to stable@<tag>` con tag inesistente da' `ERROR: The requested tag ... does not exist` (senza toccare il file).
**Conclusione**: l'app tiene `yt-dlp.exe` nella propria cartella dati (scrivibile), non in Program Files. Aggiornare con `yt-dlp.exe -U` a processo fermo (mai durante un download), leggere `--version` dopo, e cancellare `yt-dlp.exe.old` al passo successivo. Controllo versione: confrontare `--version` con l'ultima release. Se -U fallisce (rete, cartella di sola lettura) mostrare l'errore ma continuare con la copia esistente.

### e. FFmpeg: conversione con avanzamento
```
ffmpeg.exe -hide_banner -nostats -progress pipe:1 -y -i in.mp4 -vn -b:a 192k o.mp3     (exit 0, 19 blocchi)
ffmpeg.exe -hide_banner -nostats -progress pipe:1 -y -i in.mp4 -t 20 o.webm            (exit 0)
Ogni blocco (circa ogni 0,5 s): bitrate=  total_size=  out_time_us=32941474  out_time_ms=32941474  out_time=00:00:32.94
  dup_frames=  drop_frames=  speed=65.4x  progress=continue      ... ultimo blocco: progress=end
Durata totale: ffprobe -v error -show_entries format=duration -of csv=p=0 in.mp4 -> 634.694240
```
Attenzione: `out_time_ms` contiene **microsecondi** (identico a `out_time_us`), non millisecondi. Con video si aggiunge `frame=`, `fps=`.
**Conclusione**: percentuale = `out_time_us / (durata_s * 1_000_000)`, limitata a 100; la durata si legge prima con `ffprobe`; fine conversione = riga `progress=end` (e codice di uscita 0). Se la durata e' ignota mostrare avanzamento indeterminato. Leggere stdout riga `chiave=valore`; gli errori stanno su stderr.

## 3. Browser predefinito e cookie

```
reg query "HKCU\Software\Microsoft\Windows\Shell\Associations\UrlAssociations\https\UserChoice" /v ProgId
    ProgId    REG_SZ    FirefoxURL-308046B0AF4A39CB          (su questo PC)
```
Tabella ProgId -> nome per `--cookies-from-browser` (solo Firefox verificato nel registro di questo PC; gli altri dalla documentazione dei produttori / prassi nota, da riverificare alla prima prova reale):

| ProgId (inizia con) | yt-dlp |
|---|---|
| `ChromeHTML` | `chrome` |
| `MSEdgeHTM` | `edge` |
| `FirefoxURL-*` (suffisso = hash del profilo) | `firefox` |
| `BraveHTML` | `brave` |
| `OperaStable` / `Opera*` (anche `OperaGXStable`) | `opera` |
| `VivaldiHTM.*` | `vivaldi` |
| `ChromiumHTM*` | `chromium` |
| `SafariHTML` (non su Windows) | `safari` |
| `IE.HTTPS`, `AppX...` (Edge vecchio), altro | non supportato: chiedere all'utente di scegliere |

Prova (`--cookies-from-browser <b> --simulate`, stessa URL), esiti reali:
```
firefox : Extracted 224 cookies from firefox ... (estrazione e analisi OK, anche con Firefox presente)
chrome  : ERROR: could not find chrome cookies database in "C:\Users\<utente>\AppData\Local\Google\Chrome\User Data"   (Chrome non installato)
edge    : ERROR: Failed to decrypt with DPAPI. See  https://github.com/yt-dlp/yt-dlp/issues/10927  for more info
```
Edge ha fallito con la cifratura (nessun Edge aperto: solo processi WebView2) e il testo e' proprio questo; per Chrome/Edge recenti la cifratura "app-bound" rende lo stesso errore tipico con il browser aperto o chiuso. Non e' stato possibile provare Chrome (assente).
**Conclusione**: l'app legge il ProgId, lo mappa con la tabella e propone quel browser; Firefox funziona sempre. Se l'errore contiene `Failed to decrypt` o `DPAPI` o `could not find ... cookies database`, mostrare un messaggio chiaro (non l'errore grezzo): "Non riesco a leggere i cookie da <browser>. Prova con Firefox, chiudi il browser, oppure esporta un file cookies.txt" e permettere di scegliere un altro browser o un file `cookies.txt` (`--cookies <file>`). Mai scrivere cookie o il loro percorso nei log.

# Spike 10.3 — motore Android (youtubedl-android) sull'emulatore

Data 2026-12-10. Emulatore `uvd_phone` (API 37 google_apis x86_64, pagine da 4 KB), build con Kotlin 2.5.0, AGP 9.5.3, Gradle 9.6.0, JDK 21, compileSdk/targetSdk 37, minSdk 26.
Codice del test (da buttare): `kmp/androidApp/src/main/kotlin/it/uvd/app/{UvdApp,Spike,MainActivity}.kt`.
Avvio: `adb shell am start -n it.uvd.app/.MainActivity --ez spike true --es url <url>`; risultati con `adb logcat -s UVD`.
Video di prova: "Sintel" della Blender Foundation (licenza libera) su YouTube, `eRsGyueVLvQ`, 888 s.

## 1. Libreria e avvio
- Maven Central `io.github.junkfood02.youtubedl-android:{library,ffmpeg,aria2c}`: ultima = **0.18.1** (16 nov 2025). Su GitHub tutte le release 0.17.4/0.18.0/0.18.1 sono marcate "pre-release", ma 0.18.1 e' la versione pubblicata su Maven e funziona.
- `YoutubeDL.getInstance().init(this)` + `FFmpeg.getInstance().init(this)` in `Application.onCreate`: ok con AGP 9.5.3 / targetSdk 37.
- Serve `packaging { jniLibs { useLegacyPackaging = true } }` (le librerie native devono essere estratte su disco), altrimenti i binari non si eseguono.
- Build: unico avviso "Unable to strip libraries ... libffmpeg.so, libpython.so..." (innocuo). Nessun avviso sulle pagine da 16 KB; i binari arm64 (`libffmpeg.so`, `libaria2c.so`) hanno allineamento 0x4000 = compatibili 16 KB. Non verificato a runtime (emulatore a 4 KB).
- `YoutubeDL.version(ctx)` torna `null` finche' non si aggiorna; per la versione affidabile usare `execute(YoutubeDLRequest(emptyList()).addOption("--version"))`.

Conclusione: usare 0.18.1, `useLegacyPackaging = true`, init in `Application.onCreate` (su thread secondario in produzione: lo spacchettamento della prima volta e' lento).

## 2. Info, download, annullamento, aggiornamento
```
S1 before=2025.11.12
S1 update=DONE after=2026.12.06            (UpdateChannel.STABLE, ~3 s; la volta dopo: ALREADY_UP_TO_DATE)
S2 info title=Sintel - Open Movie by Blender Foundation formats=52 duration=888
S2 progress=62.6 eta=25 [download]  62.6% of ~ 7.51MiB at 136.34KiB/s ETA 00:25 (frag 106/171)
S2 files=eRsGyueVLvQ.mp4:10550780         (worstvideo+worstaudio unito da FFmpeg, in getExternalFilesDir)
S2 cancel -> true / S2c ended: CanceledException   (destroyProcessById("dl2") dopo 25 s)
S2c leftovers=eRsGyueVLvQ.f400.mp4.part:112940868
```
- Il yt-dlp incluso (2025.11.12) e' vecchio di oltre 90 giorni: senza aggiornamento `execute` ha fallito con `HTTP Error 403` (YouTube forza SABR). Dopo l'aggiornamento tutto funziona.
- L'annullamento lancia `CanceledException` e **lascia il file `.part`** (qui 112 MB): la app deve cancellarlo.
- Il callback di progresso da' percentuale, ETA e riga grezza di yt-dlp.

Conclusione: aggiornare yt-dlp (canale STABLE) al primo avvio e poi periodicamente / dopo un errore; mai fidarsi della versione inclusa. Dopo un annullamento, cancellare i `.part` e i `.ytdl` della cartella di destinazione.

## 3. Conversione di un file qualsiasi con FFmpeg incluso
- L'API `com.yausername.ffmpeg.FFmpeg` ha solo `init(ctx)` e `getInstance()`: **nessun modo di passare argomenti propri**.
- Pero' `libffmpeg.so` e' un vero eseguibile ffmpeg 7 (334 KB, `nativeLibraryDir`), con le sue librerie estratte in `noBackupFilesDir/youtubedl-android/packages/ffmpeg/usr/lib` (e `libc++_shared.so` in `.../packages/python/usr/lib`). Lanciato con `ProcessBuilder` e `LD_LIBRARY_PATH` = quelle due cartelle + `nativeLibraryDir` funziona:
```
S3 exit=0 mp3=14211385 ... audio:13878KiB ... time=00:14:48.16 bitrate=128.0kbits/s speed=81.3x
```
  (mp4 -> mp3 con `-vn -c:a libmp3lame`, 14,8 minuti in meno di 11 s). Senza il secondo percorso: `library "libc++_shared.so" not found`.
- Lanciare binari dalla cartella delle librerie native e' permesso anche con targetSdk 37; lanciarli da `files/` no (regola W^X): non copiare ffmpeg altrove.

Conclusione: il convertitore Android = `ProcessBuilder(nativeLibraryDir/libffmpeg.so, args...)` con `LD_LIBRARY_PATH` come sopra, dopo `FFmpeg.init`. Si appoggia a percorsi interni della libreria (possono cambiare tra versioni): fissare la versione 0.18.1 e tenere un test strumentato di conversione. Stesso trucco per `libffprobe.so`.

## 4. Salvataggio nella galleria (MediaStore)
`contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, {DISPLAY_NAME, MIME_TYPE, RELATIVE_PATH="Movies/Universal Video Downloader"})` + copia nello stream:
```
S4 mediastore uri=content://media/external/video/media/21
adb shell content query --uri content://media/external/video/media --projection _display_name:relative_path
Row: 0 _display_name=spike_eRsGyueVLvQ.mp4, relative_path=Movies/Universal Video Downloader/
```
Nessun permesso di archiviazione necessario (API 29+). Un secondo inserimento con lo stesso nome diventa `nome (1).mp4`.
Conclusione: scaricare in `getExternalFilesDir`, poi copiare in MediaStore a fine download e cancellare l'originale.

## 5. Cookie
`addOption("--cookies", "<cacheDir>/cookies.txt")` con un file Netscape finto + `--simulate`: `S5 cookies exit=0`, opzione accettata. youtubedl-android non offre nulla per il login (niente WebView, niente import del browser): un login via WebView va scritto a mano (estrarre i cookie con `CookieManager`, scrivere un file Netscape in `cacheDir`, cancellarlo dopo l'uso).
Conclusione: cookie sempre come file temporaneo passato a `--cookies`, mai nei log.

## 6. Dimensione APK (debug, tutte le ABI, con aria2c)
- Universale: **233 MB** (`androidApp-debug.apk`).
- Librerie native per ABI (compresse): arm64-v8a 52 MB, armeabi-v7a 46 MB, x86 51 MB, x86_64 55 MB; resto dell'app trascurabile. Un APK per sola arm64 sarebbe quindi circa 55-60 MB (stima, split non costruiti).
Conclusione: abilitare le split per ABI (o AAB) e, se serve ridurre, escludere x86/x86_64 dalla release.

## Regole per la app vera
1. yt-dlp si aggiorna a runtime (STABLE); il binario incluso diventa inutilizzabile in pochi mesi.
2. FFmpeg tramite `ProcessBuilder` su `libffmpeg.so` con `LD_LIBRARY_PATH` (sezione 3), versione libreria bloccata a 0.18.1.
3. Pulizia dei `.part` dopo annullamento; scarico in cartella privata e copia finale in MediaStore.
4. `useLegacyPackaging = true`; init fuori dal thread UI.
5. Non verificato: aria2c come downloader esterno, dispositivo reale a 16 KB, login WebView, download di piu' formati/siti diversi da YouTube.

# Spike 10.4 — Room KMP (androidx.room3) con lo stesso schema su desktop e Android

Data 2026-12-10. Codice: `kmp/shared/src/{commonMain,desktopMain,androidMain,desktopTest}/kotlin/it/uvd/app/db/`, prova Android `kmp/androidApp/.../RoomSpike.kt` (da buttare).
Comando: `cd kmp && JAVA_HOME=<jdk21> ./gradlew --no-daemon :shared:allTests :androidApp:assembleDebug`; Android: `adb shell am start -n it.uvd.app/.MainActivity --ez room true; adb logcat -s UVD`.
```
RoomSpikeTest[desktop] tests=5 failures=0 (insertAndRead, migrate1to2, readsPythonV1ReadOnly, readsPythonV0ReadOnly, readOnlyRejectsWrites)
emulatore: UVD R1 count=3 list=[T3, T2, T1] search=[T3, T1]
```
Versioni: Room **androidx.room3 3.0.3** (ultima stabile; 3.1.0 solo alpha; pacchetto `androidx.room3`, plugin Gradle id `androidx.room3`, estensione `room3 { schemaDirectory(...) }`), KSP **2.3.15** (ultima, funziona con Kotlin 2.5.0), `androidx.sqlite:sqlite-bundled` 2.7.1, kotlinx-coroutines 1.11.0.

- Entita' `HistoryEntry` = tabella Python `download_history` (stesse colonne e indice `idx_history_created_at`); DAO con insert, lista (limit/offset, piu' recenti prima), count, ricerca LIKE su titolo/piattaforma. Tutte le funzioni DAO sono `suspend`.
- Il target JVM si chiama `desktop`: le cartelle sono `desktopMain`/`desktopTest`, non `jvmMain`. KSP va aggiunto per ogni target (`kspDesktop`, `kspAndroid`, `kspDesktopTest`), non `kspCommonMainMetadata`. Serve `expect object HistoryDbConstructor : RoomDatabaseConstructor<...>` + `@ConstructedBy` (e `-Xexpect-actual-classes` per togliere un avviso).
- Migrazione: schema v1 (esportato in `shared/schemas/.../1.json`, da NON cancellare) -> v2 con colonna fittizia `note`; `MigrationTestHelper` (artefatto `room3-testing`, versione JVM con `schemaDirectoryPath`/`databasePath`/`driver`/`databaseClass`) funziona: crea la v1, inserisce, `runMigrationsAndValidate(2, listOf(MIGRATION_1_2))` valida lo schema e i dati. Non provato: la versione Android del helper (serve un test strumentato, `withDeviceTest` nel target android) e `@AutoMigration`.
- Import sola lettura del `history.db` Python (WAL, `user_version` 1 e variante 0 senza `kind`/`source_path`): `readPythonHistory` apre con `BundledSQLiteDriver.open(path, SQLITE_OPEN_READONLY)` e legge con `SELECT *` mappando le colonne per nome (colonne mancanti = valori di default). Dopo la lettura byte e data di modifica del file sono identici; una scrittura sulla connessione di sola lettura da' errore. Il file e' in WAL: se esiste ancora `-wal`/`-shm` (app Python aperta) l'apertura read-only crea/usa quei file accanto; per un import sicuro copiare prima il file (e i suoi `-wal`) in una cartella temporanea. Non provato con un `history.db` vero ne' con la cartella in sola lettura.
- Android: stesso codice, builder in `androidMain` con `BundledSQLiteDriver` (`libsqliteJni.so` aggiunta all'APK); insert + lettura + ricerca riusciti sull'emulatore `uvd_phone`. APK debug compila.
- Mancano/limiti: nessun test di Room per Android senza dispositivo (il test host Android non e' abilitato, `commonTest` gira solo su desktop); la stessa cartella `schemas` e' condivisa; Room non apre direttamente un DB Python (la sua validazione dello schema richiederebbe le stesse colonne, ordine escluso): si importa copiando le righe nel DB di Room.

**Conclusione**: Room 3.0.3 + sqlite-bundled funziona con un solo schema su desktop e Android; migrazioni testabili su desktop con `MigrationTestHelper`. L'import dal DB Python va fatto leggendo in sola lettura (copia temporanea) e inserendo nel DB di Room. Prima di usarlo davvero: aggiungere il test di migrazione strumentato su Android e provare un `history.db` reale.

# 10.3 su telefono reale (Mi A3, Android 11)

Data 2026-12-10. Xiaomi Mi A3, Android 11 (SDK 30), arm64-v8a, seriale `<seriale>`; stessa APK debug (233 MB) e stesso `am start --ez spike true` dell'emulatore, video Sintel `eRsGyueVLvQ`. Wi-Fi domestico lento e instabile (10-240 KiB/s). Nota: logcat di MIUI ha un buffer da 256 KB che si riempie in fretta: i log vanno catturati in streaming (`adb logcat -b main UVD:I '*:S' > file`) o si perdono.
- Avvio motore: `init ok ytdlp=2026.12.06` ~3 s dopo l'avvio dell'app (primo avvio con spacchettamento di Python: circa 2 min). L'esecuzione dei binari dalla cartella dati e' ammessa (avc "granted execute").
- Aggiornamento: nel primo giro `2025.11.12` -> `2026.12.06` (canale STABLE); nel secondo `ALREADY_UP_TO_DATE`, controllo ~8 s.
- getInfo: `title=Sintel - Open Movie by Blender Foundation formats=37 duration=888` (emulatore: 52 formati), ~60 s in tutto con la rete lenta (prima dell'info 12:44:15 -> 12:45:15).
- Download+merge (worst video+audio): progresso continuo (`62.2% ... frag 105/171`), poi audio e merge; 12:45:21 -> 12:50:34 = ~5 min, `eRsGyueVLvQ.mp4` 10 550 780 byte (identico all'emulatore). Tempo dominato dalla rete.
- Annullamento: `destroyProcessById` -> `true`, `CanceledException`, `leftovers=` vuoto (16 s dopo il via non c'era ancora un `.part`; la pulizia dei `.part` resta da fare nell'app).
- FFmpeg: `libffmpeg.so` in `lib/arm64/` (317 KB), `exit=0 mp3=14211385`, `audio:13878KiB time=00:14:48.16 speed=20.6x`, ~43 s (emulatore 81x / <11 s).
- MediaStore: insert ok `content://media/external/video/media/279031`, query: `_display_name=spike_eRsGyueVLvQ.mp4, relative_path=Movies/Universal Video Downloader/, _size=10550780`; il secondo giro ha creato `spike_eRsGyueVLvQ (1).mp4`. Nessun permesso richiesto.
- Cookie: `--cookies` + `--simulate` -> `exit=0`.
- Spazio: `run-as` dati app 144 MB totali (no_backup 125 MB = Python+FFmpeg spacchettati, cache 19 MB con l'mp3 di prova), file esterni 10 MB; APK installato 233 MB.
- Android 11: nessun dialogo di permessi comparso (telefono sbloccato non toccato); scoped storage: `getExternalFilesDir` e MediaStore funzionano senza permessi.
- Pulizia: video spike cancellati dalla galleria (`content delete`, 0 righe `spike`) e da `files/dl*`; mp3 di prova rimosso.

**Conclusione**: identico all'emulatore per funzionamento (stessi byte di output, stessi risultati di ogni passo). Differenze: ~4x piu' lento nella conversione (20x vs 81x del tempo reale), download dipendente dalla rete, 37 formati contro 52 (YouTube serve client diversi), spacchettamento iniziale di ~2 min da gestire con una schermata di attesa. Il telefono (pagine da 4 KB, Android 11) esegue yt-dlp, FFmpeg e MediaStore senza permessi. Resta il rischio 16 KB non verificato (dispositivo non a 16 KB).
