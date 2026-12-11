# Handoff
Aggiornato: 2026-12-11 (Windows) · Stato: **AllDown 1.0.3** pubblicata (release `v1.0.3` su GitHub con `.msi`, `.deb` e i due `.apk`), installata e provata su Windows, Linux e telefono. App Python ritirata (resta nella storia git). Il progetto è **pubblico** (`NevermindiD/AllDown`); il vecchio repo privato è solo archivio.

## Next session
1. `git pull origin master`.
2. Primo messaggio all'utente: la lista «Da fare» di `docs/da-fare.md` (regola in CLAUDE.md), poi si fa solo ciò che sceglie.
3. Prompt dell'utente: «continua dal file docs/handoff.md».

## Next goals (da `docs/da-fare.md`)
1. **Telefono, Convertitore «non trova il file»** (segnalato dall'utente). Da riprodurre sul Mi A3 (`adb`). Percorso: `AndroidConvertHost.pickFile` (`AndroidHosts.kt`) → `Pickers.open(arrayOf("video/*", "audio/*"))` (`Pickers.kt`) → `MediaStorage.localize` (`Media.kt`, copia privata in `cacheDir/convert/in-*`). Ipotesi non ancora verificate: il selettore di sistema non mostra l'album «AllDown» o i file sotto `Movies/`; la copia privata fallisce; «Converti» dalla Cronologia passa un `content://` che il Convertitore tratta come percorso. Chiedere all'utente se il file manca dall'elenco o se l'app dice che non lo trova. Privacy: non elencare i media dell'utente, solo i file creati dall'app.
2. **Convertitore più completo** (PC e telefono): chiedere all'utente quali funzioni vuole (taglio, qualità, risoluzione, senza audio, più file insieme…), poi proporre la più piccola che basta.
3. **Stima del peso del file** prima di scaricare o convertire («circa 85 MB»). Download: yt-dlp dà `filesize`/`filesize_approx` per formato (l'analisi li legge già: `expectedBytes` in `Queue.kt`); quando mancano stimare con bitrate × durata, sommare video e audio, dire sempre «circa». Conversione: bitrate × durata dalla lettura FFmpeg del file.
4. iPhone: provare `docs/iphone.md` su un iPhone vero (serve l'utente con un iPhone).

## Nuova versione
Alzare `APP_VERSION` in `kmp/shared/src/commonMain/kotlin/it/uvd/app/AppInfo.kt` (con lo stesso numero l'`.msi` rifiuta di aggiornare quello installato), rifare `.msi` e `.apk` da Windows e `.deb` da Linux. Nomi in `dist/`: `AllDown-X.Y.Z.msi`, `AllDown-arm64.apk`, `AllDown-armeabi-v7a.apk`, `alldown_X.Y.Z_amd64.deb`; poi `gh release create vX.Y.Z` con i quattro file.

## Your turn
Nessuna prova in sospeso. Per il punto 1 serve la tua risposta: il file non compare nell'elenco, oppure lo scegli e l'app dice che non lo trova?

## Good to know
- Windows: `JAVA_HOME=$HOME/AppData/Local/Programs/jdk-21 ./gradlew ...` dentro `kmp/`; Android SDK in `%LOCALAPPDATA%\Android\Sdk`; build pesanti con `~/.claude/scripts/watch.sh --heavy`.
- Linux: copia di lavoro `~/AllDown`; `JAVA_HOME=$(echo ~/.local/share/jdk21-dl/jdk-21*)`; `fakeroot` e `dpkg-dev` presenti.
- Telefono di prova: Xiaomi Mi A3 (Android 11) via `adb`; app `it.uvd.app`; video in `Movies/AllDown`.
- Commit con l'email anonima di GitHub già impostata nella cartella; mai email personale, nome utente del PC o seriali nei file.
- Cartella dati interna ancora `UniversalVideoDownloader`, di proposito (chi aggiorna non perde la cronologia).
- Su Windows resta la cartella `.venv` (~800 MB) della vecchia app Python: non serve più; si cancella solo su richiesta dell'utente.
- `taskkill`/`Stop-Process` sono bloccati: Gradle con `--no-daemon`.
- Scelte approvate: `docs/decisioni.md`; regole tecniche: `docs/spike.md`; aspetto: `docs/mockups/full-app/finale.html`.
