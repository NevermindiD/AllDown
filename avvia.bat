@echo off
setlocal
title Universal Video Downloader
cd /d "%~dp0"

set "VPY=.venv\Scripts\python.exe"

rem Un ambiente creato su un altro PC non parte (punta a un Python che qui non c'e'): va ricreato
if exist "%VPY%" (
    "%VPY%" -c "import sys" >nul 2>&1
    if errorlevel 1 (
        echo [!] L'ambiente virtuale non funziona su questo PC: lo ricreo.
        rmdir /s /q .venv
    )
)

if not exist "%VPY%" (
    echo [!] Ambiente virtuale non trovato. Creazione in corso...
    call :crea_venv
    if errorlevel 1 goto :senza_python
    "%VPY%" -c "import sys; sys.exit(sys.version_info < (3, 12))"
    if errorlevel 1 (
        rmdir /s /q .venv
        goto :senza_python
    )
    "%VPY%" -m pip install -r requirements.txt
    if errorlevel 1 (
        rmdir /s /q .venv
        goto :errore
    )
)

rem Dipendenze aggiunte da una versione piu' recente del programma
"%VPY%" -c "import PySide6, yt_dlp, imageio_ffmpeg" >nul 2>&1
if errorlevel 1 (
    echo [!] Installazione delle dipendenze mancanti...
    "%VPY%" -m pip install -r requirements.txt
    if errorlevel 1 goto :errore
)

echo [*] Avvio di Universal Video Downloader...
"%VPY%" app.py
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [X] L'applicazione si e' interrotta con un errore (Codice: %ERRORLEVEL%).
)
echo.
pause
exit /b 0

:crea_venv
py -3.12 -m venv .venv >nul 2>&1 && exit /b 0
py -3 -m venv .venv >nul 2>&1 && exit /b 0
python -m venv .venv >nul 2>&1 && exit /b 0
exit /b 1

:senza_python
echo [X] Serve Python 3.12 o piu' recente: installalo da https://www.python.org/downloads/
echo     ^(spunta "Add python.exe to PATH"^) e riavvia avvia.bat.
pause
exit /b 1

:errore
echo [X] Installazione delle dipendenze fallita. Controlla la connessione e riprova.
pause
exit /b 1
