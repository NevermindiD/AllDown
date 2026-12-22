# Pacchetto Linux di una nuova versione

Istruzioni per l'agente sul computer Linux. Si usano quando su GitHub c'è già la release `vX.Y.Z` con i file per Windows e Android
e manca solo il pacchetto `.deb`. Ultima completata: **1.0.13** (2026-12-19, «Latest»). Da completare: **1.0.14** (pre-release pubblicata da Windows il 2026-12-22 con `.msi` e `.apk`). La `v1.0.12` resta pre-release senza `.deb`: non serve completarla.

Prompt dell'utente sul computer Linux: «segui docs/linux-release.md».

## Passi
1. Aggiornare la copia di lavoro: `cd ~/AllDown && git pull origin master`.
2. Controllare il numero di versione: `grep APP_VERSION kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` deve dire `X.Y.Z`.
3. Preparare il pacchetto (pesante, qualche minuto):
   ```
   cd ~/AllDown/kmp
   export JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*)
   ~/.claude/scripts/watch.sh --heavy 10m ../build-deb.log -- ./gradlew --no-daemon :desktopApp:packageDeb
   ```
   Il file esce in `kmp/desktopApp/build/compose/binaries/main/deb/`. Copiarlo in `~/AllDown/dist/` col nome `alldown_X.Y.Z_amd64.deb`.
   Servono `fakeroot` e `dpkg-dev` (già installati).
4. Provarlo con l'utente: `sudo apt install ./dist/alldown_X.Y.Z_amd64.deb` (l'utente lo digita con `! ` davanti, chiede la password).
   Poi l'utente apre AllDown e controlla, con passi numerati (le prove le può fare anche l'agente se l'utente lo chiede, con una copia isolata
   tramite `~/.claude/scripts/isolate.sh`, senza toccare l'AllDown vero dell'utente):
   - Informazioni (menu Aiuto) dice «Versione 1.0.14».
   - Novità 1.0.14 da provare su Linux: Convertitore → «Scegli file» su un file con faccine nel nome (es. `Prova 😀.mp4`, cartella con emoji compresa): si legge e si converte (prima «Non riesco a leggere questo file»). Stessa prova con «Usa un file cookies.txt…» su un file `cookies 😀.txt`. Se fallisce ancora: scrivere nel registro i codici dei caratteri che restituisce `FileDialog` (`NativeFileDialog.kt`, `repairMangledUtf8`).
   - GIF (novità 1.0.14): un video di prova in GIF; il peso vero è vicino al «Peso previsto» (entro circa il 40%) e i colori sono puliti.
   - «Accesso con account» su Linux: c'è la scelta del browser e «Usa un file cookies.txt…», NON «Accedi a un sito…» (è solo del telefono).
   - Convertitore → «Mostra nella cartella» su una GIF convertita: il gestore dei file si apre con la GIF selezionata (come nella 1.0.13).
   - Tasto Tab sulle schede: il bordo azzurro non taglia «Cronologia»; «Convertitore» sta su una riga; passando il mouse l'evidenziazione è arrotondata.
   - Scaricare un video con emoji o simboli nel titolo: finisce «Scaricato» (non «Qualcosa è andato storto»); il file ha le emoji nel nome.
   - A fine download i pulsanti stanno sotto il titolo; «Mostra nella cartella» apre il gestore dei file con il file SELEZIONATO (novità Linux: dbus `FileManager1`); se non riesce, la riga lo dice.
   - «Controlli di sicurezza»: un secondo clic sul titolo la richiude.
   - Analizzare `https://t.me/hfc_revival/42464` → «Telegram non mostra questo post fuori dalla sua app: aprilo in Telegram.»; un link TikTok che chiede l'accesso → messaggio «…il sito lo mostra solo a chi ha fatto l'accesso…». Nel registro c'è la riga «analyze failed, exit …: …» senza percorsi dei cookie.
   - Convertitore (file di prova fatti con ffmpeg): un MP3 → «Video» spento con «Questo file ha solo l'audio»; un MP4 senza audio → «Audio» spento; un video di 75 s in GIF → «GIF molto lunga…»; un MP4 in MP4 → «Il file è già in questo formato…».
   - Video da `ita.xhamster.com/videos/…-xhScFIm` (copertina con estensione strana `.jpg.v1626879180`): il download finisce con «Scaricato senza copertina: il sito la manda in un formato non sicuro.» (solo analizzare e scaricare in una cartella di prova, poi cancellare il file).
   - Convertitore: senza cartella scelta, «Salva in» propone la cartella dei download (`~/Video/AllDown` o `~/Videos/AllDown`); finita la conversione, «Mostra nella cartella» nella riga apre quella cartella col file selezionato.
   - Se un download con i sottotitoli dà «Troppe richieste (errore 429)», non è un difetto del pacchetto: YouTube blocca i sottotitoli (voce già in `docs/da-fare.md`). Riprovare senza sottotitoli (Opzioni).
   - Il selettore tra le schede segnalato «buggato» su Linux nella 1.0.6 era il riquadro azzurro: chiedere all'utente se ora è a posto.
5. Se va tutto bene, aggiungere il file alla release e sistemare il nome nelle note:
   ```
   cd ~/AllDown
   gh release upload vX.Y.Z dist/alldown_X.Y.Z_amd64.deb
   gh release view vX.Y.Z --json body -q .body > /tmp/notes.md   # togliere «(in arrivo)» dalla riga di Linux e salvare
   gh release edit vX.Y.Z --notes-file /tmp/notes.md --prerelease=false --latest
   ```
6. In `docs/da-fare.md` spostare in «Fatte» la voce della nuova versione, con la data; commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- Non avviare `:desktopApp:run` in primo piano.
