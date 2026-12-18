# Pacchetto Linux di una nuova versione

Istruzioni per l'agente sul computer Linux. Si usano quando su GitHub c'è già la release `vX.Y.Z` con i file per Windows e Android
e manca solo il pacchetto `.deb`. Versione attuale da completare: nessuna (la 1.0.6 è già pubblicata; alla prossima versione scrivere qui il numero).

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
   Poi l'utente apre AllDown e controlla, con passi numerati:
   - Scarica: incolla un link, Analizza, nella lista Qualità ogni voce dice «circa … MB», sopra «Scarica» c'è «Peso previsto»;
     in Opzioni «Limita la velocità» è una tendina che, chiusa, mostra «Nessun limite».
   - Convertitore: sceglie due file insieme (Ctrl + clic), compare «2 file scelti»; «Altre opzioni» → «Togli l'audio» fa calare il peso; Converti.
   - Dopo il primo download e la prima conversione compare anche «Tempo previsto».
   - Se esisteva la cartella `~/Videos/Universal Video Downloader`, al primo avvio i file passano in `~/Videos/AllDown` e la Cronologia li apre ancora.
5. Se va tutto bene, aggiungere il file alla release e sistemare il nome nelle note:
   ```
   cd ~/AllDown
   gh release upload vX.Y.Z dist/alldown_X.Y.Z_amd64.deb
   gh release view vX.Y.Z --json body -q .body > /tmp/notes.md   # togliere la riga «(in arrivo)» e salvare
   gh release edit vX.Y.Z --notes-file /tmp/notes.md
   ```
6. In `docs/da-fare.md` spostare in «Fatte» la voce della nuova versione, con la data; commit e `git push origin master`.

## Regole
- Mai email personale, nome utente del PC o seriali nei file e nei commit (il progetto è pubblico).
- Non avviare `:desktopApp:run` in primo piano.
