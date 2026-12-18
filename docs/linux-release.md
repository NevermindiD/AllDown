# Pacchetto Linux di una nuova versione

Istruzioni per l'agente sul computer Linux. Si usano quando su GitHub c'è già la release `vX.Y.Z` con i file per Windows e Android
e manca solo il pacchetto `.deb`. Versione attuale da completare: **1.0.10** (release `v1.0.10`, creata da Windows come «pre-release» con `.msi` e `.apk`).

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
   - Al primo avvio, aprire subito il Convertitore: se c'è l'avviso «FFmpeg non è installato», deve sparire da solo appena il motore finisce di installarsi.
   - Informazioni (menu Aiuto) dice «Versione 1.0.10».
   - Clic su Convertitore, Cronologia, Scarica: nessun riquadro azzurro attorno alla scheda scelta (solo la pillola dietro l'icona); con il tasto Tab invece il bordo azzurro compare.
   - Scarica: sotto il campo del link c'è «Incolla da solo i link copiati» anche prima di qualsiasi analisi. Spuntarla, copiare un link dal browser, tornare su AllDown: il link è nel campo da solo e l'analisi NON parte.
   - Con un video già analizzato sullo schermo e la casella attiva, copiare un altro link e tornare su AllDown: compare «Hai copiato un link nuovo (…): usarlo al posto di questo video?» con «Sì»/«No». «No» lascia il risultato; «Sì» mette il link nuovo e toglie il risultato, senza analizzare.
   - Convertitore, formato «gif»: compare «Peso previsto: circa …».
   - Convertitore → «Scegli file»: si apre la finestra di scelta file di Linux (GTK), con più file selezionabili (Ctrl + clic).
   - Con AllDown aperto e ridotto a icona, cliccare di nuovo l'icona di AllDown: torna davanti la finestra aperta, senza l'avviso «già aperto».
   - Dopo «Scarica» sotto il tasto compare «In lista: 1 in corso o in attesa»; finito il download la riga mostra il peso.
   - Se un download con i sottotitoli dà «Troppe richieste (errore 429)», non è un difetto del pacchetto: YouTube blocca i sottotitoli (voce già in `docs/da-fare.md`). Riprovare senza sottotitoli (Opzioni).
   - Il selettore tra le schede segnalato «buggato» su Linux nella 1.0.6 era il riquadro azzurro: chiedere all'utente se ora è a posto.
5. Se va tutto bene, aggiungere il file alla release e sistemare il nome nelle note:
   ```
   cd ~/AllDown
   gh release upload vX.Y.Z dist/alldown_X.Y.Z_amd64.deb
   gh release view vX.Y.Z --json body -q .body > /tmp/notes.md   # togliere la riga «(in arrivo)» e salvare
   gh release edit vX.Y.Z --notes-file /tmp/notes.md --prerelease=false --latest
   ```
6. In `docs/da-fare.md` spostare in «Fatte» la voce della nuova versione, con la data; commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- Non avviare `:desktopApp:run` in primo piano.
