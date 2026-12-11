# Universal Video Downloader sul telefono Android

Questa guida spiega come mettere l'app sul telefono, senza passare dal Play Store.

## 1. Il file da installare

Nella cartella `dist` del progetto trovi due file:

- `UniversalVideoDownloader-arm64.apk`: è quello giusto per quasi tutti i telefoni (anche il tuo).
- `UniversalVideoDownloader-armeabi-v7a.apk`: solo per telefoni molto vecchi. Se non sei sicuro, usa il primo.

## 2. Installare l'app

1. Porta il file sul telefono: collega il telefono al PC con il cavo e copia il file nella cartella "Download" del telefono (oppure caricalo su un tuo spazio online e scaricalo dal telefono).
2. Sul telefono apri l'app "File" (o "Gestione file") e tocca il file `.apk`.
3. La prima volta Android dice che l'app non può installare app sconosciute. Tocca **Impostazioni**, attiva **Consenti da questa fonte** per l'app "File", poi torna indietro con la freccia.
4. Tocca **Installa**. Se compare un avviso di Play Protect ("app non verificata"), tocca **Installa comunque**: l'app l'abbiamo fatta noi e non è nel Play Store.
5. Tocca **Apri**. Vedi la schermata "Avvio…" e poi la schermata **Scarica** con il campo del link.

## 3. Primo avvio

- Al primo avvio l'app prepara il motore di download: può servire circa 2 minuti. Resta sulla schermata finché compare il campo del link.
- Quando Android lo chiede, tocca **Consenti** per le notifiche: servono a vedere l'avanzamento dei download anche a schermo spento.

## 4. Scaricare da YouTube (o da altri siti)

1. Nell'app di YouTube apri il video e tocca **Condividi**.
2. Nell'elenco scegli **Universal Video Downloader**.
3. L'app si apre e analizza il link da sola. Scegli la qualità e tocca **Scarica**.
4. Puoi spegnere lo schermo: il download continua e una notifica mostra l'avanzamento.

Il menu **⋮** in alto a destra ha due voci: **Aggiorna motore di download** (da usare se un sito smette di funzionare) e **Informazioni** (versione e licenze).

## 5. Dove finiscono i video

I video vanno nella cartella **Movies** del telefono e compaiono anche nella Galleria. Gli audio (mp3) vanno in **Music**. Dalla scheda **Cronologia** puoi aprirli o condividerli.

## 6. Aggiornare l'app

Quando c'è un nuovo file `.apk`, copialo sul telefono e toccalo come sopra: si installa **sopra** quello vecchio, senza cancellare niente (cronologia e impostazioni restano). Funziona perché ogni versione è firmata con la stessa chiave.

## 7. Attenzione: la chiave di firma

Il file `%USERPROFILE%\.uvd\uvd-release.jks` è la chiave che firma l'app. **Conservalo con cura**: fanne una copia su una chiavetta o nel tuo spazio online privato, e non condividerlo con nessuno. La sua password è nel file `kmp\keystore.properties`, che resta solo sul tuo PC (non va mai su GitHub).

Se perdi la chiave, le versioni future non si potranno più installare sopra quella vecchia: dovrai disinstallare l'app (perdendo la cronologia) e installare quella nuova.
