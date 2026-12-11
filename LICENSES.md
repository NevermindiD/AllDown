# Licenze dei Componenti Utilizzati

Questo progetto integra e si basa sui seguenti strumenti e librerie open-source:

| Componente | Ruolo | Licenza | Link Ufficiale |
| :--- | :--- | :--- | :--- |
| **Python** | Linguaggio di programmazione | PSF License | https://www.python.org/ |
| **PySide6 (Qt for Python)** | Framework interfaccia grafica desktop | LGPLv3 / Commercial | https://wiki.qt.io/Qt_for_Python |
| **yt-dlp** | Motore di estrazione e download da piattaforme video | The Unlicense | https://github.com/yt-dlp/yt-dlp |
| **imageio-ffmpeg** | Fornisce l'eseguibile FFmpeg quando non c'è nel sistema | BSD-2-Clause | https://github.com/imageio/imageio-ffmpeg |
| **FFmpeg** (binario incluso da imageio-ffmpeg) | Unione dei flussi, conversioni, lettura dei metadati | GPLv3 (build del pacchetto) / LGPLv2.1+ | https://ffmpeg.org/ |
| **SQLite** | Database locale (modulo `sqlite3` di Python) | Public Domain | https://www.sqlite.org/ |
| **pytest** (solo sviluppo) | Test automatici | MIT License | https://docs.pytest.org/ |

## Cosa cambia se distribuisci il programma ad altri

Usarlo a titolo personale non impone obblighi particolari. Se invece **consegni l'eseguibile a terzi** (per esempio
creato con PyInstaller):

- **FFmpeg**: il binario che `imageio-ffmpeg` scarica è una build che include componenti **GPL**. Distribuirlo
  insieme al programma comporta gli obblighi della GPL: indicare la licenza, fornire il testo e offrire l'accesso al
  codice sorgente della build (https://ffmpeg.org/ e il sito da cui il binario proviene). In alternativa non
  includere FFmpeg e chiedere all'utente di installarlo: il programma lo cerca nel `PATH` prima di usare quello incluso.
- **PySide6 / Qt (LGPLv3)**: va bene per un programma non commerciale a condizione che l'utente possa sostituire le
  librerie Qt. Per questo l'eseguibile va creato in modalità **cartella** (`--onedir`), non in un unico file
  (`--onefile`), che nasconderebbe le librerie. Allega il testo della LGPLv3 e l'indicazione che Qt è usato.
- **yt-dlp (Unlicense)**: nessun obbligo, ma conviene citarlo.

Tutti i software di terze parti rimangono di proprietà dei rispettivi autori.
Questo progetto è realizzato a scopo personale e didattico nel rispetto dei termini di servizio delle piattaforme e delle normative vigenti.
