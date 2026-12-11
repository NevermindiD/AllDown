# Licenze dei componenti

AllDown si basa su questi programmi e librerie open source:

| Componente | Ruolo | Licenza | Link |
| :--- | :--- | :--- | :--- |
| **Kotlin**, **Compose Multiplatform** | Linguaggio e interfaccia (PC e telefono) | Apache 2.0 | https://kotlinlang.org/ · https://www.jetbrains.com/compose-multiplatform/ |
| **AndroidX** (Room, SQLite, Material 3, …) | Database locale e componenti Android | Apache 2.0 | https://developer.android.com/jetpack/androidx |
| **kotlinx.coroutines**, **kotlinx.serialization** | Lavoro in sottofondo, lettura dei dati di yt-dlp | Apache 2.0 | https://github.com/Kotlin |
| **yt-dlp** | Motore di download | Unlicense | https://github.com/yt-dlp/yt-dlp |
| **FFmpeg** | Unione dei flussi, conversioni, lettura dei file | GPL (build usate: BtbN su PC, youtubedl-android su telefono) | https://ffmpeg.org/ · https://github.com/BtbN/FFmpeg-Builds |
| **Deno** | Esegue il JavaScript che YouTube richiede (solo PC) | MIT | https://github.com/denoland/deno |
| **youtubedl-android** | yt-dlp e FFmpeg dentro l'app Android | GPL-3.0 | https://github.com/yausername/youtubedl-android |
| **SQLite** | Formato del database | Pubblico dominio | https://sqlite.org/copyright.html |

## Come sono inclusi

- **Sul PC** yt-dlp, FFmpeg e Deno **non sono dentro l'installatore**: l'app li scarica al primo avvio dai siti
  ufficiali e ne controlla l'integrità. Restano programmi separati, ciascuno con la sua licenza.
- **Sul telefono** yt-dlp e FFmpeg arrivano dentro l'app tramite youtubedl-android (GPL-3.0). Chi distribuisce
  l'APK deve rispettare la GPL: indicarne la licenza e rendere disponibile il codice sorgente, che è questo progetto
  insieme a quello di youtubedl-android e di FFmpeg ai link sopra.

La finestra «Informazioni» dell'app mostra le stesse indicazioni.

Tutti i programmi di terze parti restano di proprietà dei rispettivi autori. AllDown è realizzato a scopo personale
e didattico; usalo solo per contenuti che hai il diritto di scaricare.
