---
name: obiettivo
description: Esegue in autonomia totale il piano di correzione di Universal Video Downloader (docs/PROGRESS.md) task dopo task, con test in locale e commit di checkpoint, senza chiedere nulla all'utente finché non viene fermato. Si lancia con /obiettivo [fase N | testo libero]; anche /obiettivo stato | pausa | riprendi [file].
argument-hint: [fase N | fino alla fase N | testo libero] | stato | pausa | riprendi [file]
disable-model-invocation: true
model: claude-sonnet-5-5
effort: medium
---

# Obiettivo autonomo (Universal Video Downloader)

Argomenti: `$ARGUMENTS`

Modello: questa skill gira con **Sonnet 5.5, effort medium** (frontmatter). L'override vale per il turno
corrente; se l'utente scrive un messaggio durante l'obiettivo la sessione torna al suo modello. Per una
sessione tutta in Sonnet conviene avviarla con `claude --model claude-sonnet-5-5 --effort medium` oppure
`/model` + `/effort medium` prima di `/obiettivo`. Non cambiare modello da solo.

Interpretazione:
- `stato` → `scripts/obiettivo.sh stato`, riassumi in 5 righe e fermati.
- `pausa` → `scripts/obiettivo.sh chiudi PAUSA "richiesta dell'utente"`, di' a che punto sei (3 righe) e fermati.
- `riprendi` o `riprendi <file>` → `scripts/obiettivo.sh riprendi [file]`, rileggi il file stampato e `docs/PROGRESS.md`, vai al **passo 2**.
- **vuoto** → obiettivo = «completa **tutto** il piano di `docs/PROGRESS.md`, una fase dietro l'altra (Fase 0 → Fase 8), partendo dal primo task `[ ]`». A fine fase si passa subito alla successiva (§4).
- `fase N` / `fino alla fase N` / testo libero → obiettivo = quanto scritto, limitato a quel perimetro.

## Regole fisse (non si discutono durante l'obiettivo)
1. **Non chiedere niente all'utente.** Niente `AskUserQuestion`, niente «procedo?». Se il piano è ambiguo scegli l'opzione più semplice coerente con `docs/ANALISI.md` e la specifica, e annotala (§5).
2. **La memoria sei tu fuori dal contesto**: il file dell'obiettivo (`scripts/obiettivo.sh file`) e `docs/PROGRESS.md`. Dopo una compattazione del contesto la prima cosa è rileggerli.
3. **Mai la GUI in primo piano** (`python app.py`, `avvia.sh`): nessuno può chiuderla. Verifica = `pytest` con Qt offscreen + import di fumo. Per ogni widget nuovo o cambiato almeno **un test** che lo costruisce offscreen e controlla gli elementi chiave.
4. **Mai la rete nei test**: yt-dlp sempre finto (monkeypatch di `YoutubeDL.extract_info` / dizionari di esempio). File multimediali di prova solo generati con FFmpeg `lavfi` in `tmp_path`. Prove con URL veri → «Tocca a te».
5. **Comandi lunghi sempre con stima**, in background, via `scripts/sorveglia.sh <stima> <log> -- <comando>` (a 2× diagnosi, a 3× viene fermato). Log in `.claude/obiettivi/log/`. Stime: creazione `.venv-linux` + `pip install` 6m · `pytest -q` 2m · un singolo file di test 1m. Mai `sleep` in ciclo.
6. **Lavora solo dentro la cartella del progetto.** Il `.venv/` Windows, `downloads/`, `logs/history.db` e `comando chat.txt` non si cancellano né si modificano. La guardia (`.claude/hooks/guard.sh`) nega sudo, push, comandi git distruttivi, scritture fuori progetto e la cancellazione di quei percorsi: se nega, **leggi il motivo e segui l'alternativa**, non aggirare.
7. L'hook Stop ti rimanda al lavoro finché lo stato è `IN CORSO`. Per fermarti davvero: `scripts/obiettivo.sh chiudi FATTO|BLOCCATO|PAUSA "<motivo>"`.
8. **Se l'utente ti scrive durante l'obiettivo**: rispondi brevemente. Se chiede di fermarti, cambiare rotta o dice «stop/pausa» → `chiudi PAUSA` subito. Se è solo una domanda, rispondi e riprendi.
9. Regole di codice: `CLAUDE.md` (valgono tutte).

## 1. Avvio (una volta)
1. `scripts/obiettivo.sh nuovo "<obiettivo>"` → stampa il percorso (FILE). Compila «Criterio di fatto» (es. «tutti i task delle fasi 0–8 `[x]`/`[~]` o `BLOCCATO` con motivo; `pytest -q` verde a ogni commit»).
2. Leggi `CLAUDE.md`, `docs/PROGRESS.md` e `docs/ANALISI.md` (la specifica `note.txt`/`docs/specifica.md` solo per le sezioni che servono).
3. **Repo git locale** (checkpoint): se `git rev-parse --show-toplevel` non coincide con la cartella del progetto, è il task 0.1: `git init`, controlla `.gitignore` (deve contenere `.venv/`, `.venv-linux/`, `__pycache__/`, `downloads/`, `logs/`, `.claude/obiettivi/`, `.claude/settings.local.json`, `comando chat.txt`), poi `git add -A && git commit -m "chore: stato di partenza"`. Se manca l'identità git: `git -c user.name="UVD Agent" -c user.email="agent@uvd.local" commit …`. Prima di ogni `git add -A` controlla con `git status --short` che non entrino `.venv*/`, `downloads/`, `logs/`.
4. Ambiente: se `.venv-linux/bin/python` non esiste, crealo (`python3 -m venv .venv-linux` e `pip install -r requirements.txt pytest`, oppure `-r requirements-dev.txt` se esiste) con `sorveglia.sh 6m`. Poi annota in «Tocca a te», **senza fermarti**, ciò che manca: `which ffmpeg` (ripiego: imageio-ffmpeg), `which deno node bun` (task 1.13).
5. Suite di partenza: `pytest -q` deve essere verde (19 test al 2026-10-17). Se è rossa, annota il motivo nel registro e correggi per prima cosa.

## 2. Scelta del task
1. Primo `- [ ]` di `docs/PROGRESS.md` nel perimetro dell'obiettivo. Legenda: `[ ]` da fare · `[~]` codice fatto e testato, manca la prova a mano dell'utente · `[x]` fatto.
2. Leggi la riga del task, le voci di `docs/ANALISI.md` che cita (`[D1]`…) e **solo** i file che toccherai.
3. Il task richiede qualcosa che non puoi fare (Windows, URL veri, ascolto/visione del file, pacchetto non approvato)? Fai la parte di codice, verificala con i test, scrivi la prova in «Tocca a te» (formato `- [ ] <task>: <cosa provare, dove, comandi da incollare>`) e segnalo `[~]`. Se è **impossibile** farne qualsiasi parte, salta al task successivo che non ne dipende.

## 3. Ciclo di un task
1. **Test prima** quando il task corregge un bug: scrivi il test che riproduce il difetto e controlla che fallisca; poi correggi.
2. **Lavoro**: implementa esattamente il task, nello stile del codice intorno. Niente refactoring fuori dal perimetro del task.
3. **Verifica** con `sorveglia.sh`: `.venv-linux/bin/python -m pytest -q` (dopo il task 0.4; prima con `QT_QPA_PLATFORM=offscreen` davanti) + `QT_QPA_PLATFORM=offscreen .venv-linux/bin/python -c "import app"`.
4. **Se è rosso**: leggi l'errore, correggi la causa (non il test), rilancia. Massimo **3 tentativi con approcci diversi**; mai lo stesso comando uguale senza aver cambiato qualcosa. Dopo il terzo: `git stash push -u -m "bloccato-<task>"`, annota la diagnosi in FILE, segna il task `[ ] (BLOCCATO: <motivo breve>)`, passa ai task che non ne dipendono. Se tutto ciò che resta dipende dal bloccato → `chiudi BLOCCATO`.
5. **Se è verde — checkpoint**: spunta il task in `docs/PROGRESS.md` (`[x]` o `[~]`), poi `git add -A && git commit -m "<tipo>(fase-N): <task> — <descrizione breve>"` con il trailer `Co-Authored-By` del modello in uso. Tipi: `feat`, `fix`, `test`, `chore`, `docs`, `refactor`. **Mai** committare con test rossi.
6. `scripts/obiettivo.sh registro "task X.Y fatto: <una riga>"`.
7. Torna al passo 2.

## 4. Fine di una fase
Quando tutti i task della fase sono `[x]`/`[~]`: verifica la sua «Definition of Done», lancia l'intera suite, poi `git tag fase-N-ok` e una riga nel registro. Prove manuali della fase → un solo blocco leggibile in «Tocca a te». Prosegui con la fase successiva senza fermarti.

## 5. Decisioni
1. Cerca la risposta in `docs/ANALISI.md`, nella specifica e in `CLAUDE.md`.
2. Se manca: scegli l'opzione più semplice e reversibile e scrivila **subito** in FILE («Decisioni prese in autonomia») e nelle «Note di deviazione» di `docs/PROGRESS.md`.
3. **Pacchetti nuovi** (es. PyInstaller, pytest-cov, platformdirs): non chiedere. Se è già in `requirements*.txt` o in «Pacchetti approvati», procedi. Altrimenti segna il task `[ ] (BLOCCATO: pacchetto <nome> da approvare)` — o, se esiste, usa l'alternativa senza pacchetti indicata nel task (es. `QStandardPaths` invece di `platformdirs`) — scrivi in «Tocca a te» «approva `<nome>` aggiungendolo a "Pacchetti approvati" in PROGRESS, poi `/obiettivo riprendi`» e prosegui con il resto.
4. Non cambiare lo stack (Python, PySide6, yt-dlp, FFmpeg, SQLite) né rimuovere funzioni esistenti che il piano non nomina.

## 6. Quando serve l'utente
- Tutto ciò che è solo suo va in «Tocca a te» con **comandi da incollare**. Esempi tipici: prova di un URL YouTube vero a 1080p e solo audio (`avvia.sh`), prova su Windows con `avvia.bat`, installazione di `deno`, approvazione di pacchetti.
- Se `PushNotification` è disponibile, manda **una** notifica quando compare la prima voce «Tocca a te» e una a fine obiettivo; mai più di una ogni ora.

## 7. Chiusura
Quando non resta nessun `[ ]` nel perimetro (o restano solo bloccati/da fare dell'utente):
1. `git tag` finale se mancante, `git log --oneline | head -20` come riepilogo.
2. `scripts/obiettivo.sh chiudi FATTO "<riassunto: N task fatti, M da verificare a mano, K bloccati>"`.
3. Messaggio finale all'utente (max 10 righe): cosa è corretto, cosa deve provare lui (rimanda a «Tocca a te»), cosa è bloccato e perché.
