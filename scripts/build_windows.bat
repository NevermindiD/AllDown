@echo off
rem Builds the Windows folder distribution. Run on Windows, from anywhere.
cd /d "%~dp0\.."

if not exist ".venv\Scripts\python.exe" (
    echo [X] Ambiente virtuale non trovato: avvia prima avvia.bat una volta.
    exit /b 1
)

.\.venv\Scripts\python.exe -m pip install -r requirements-build.txt
if errorlevel 1 exit /b 1

.\.venv\Scripts\python.exe -m PyInstaller packaging\uvd.spec --noconfirm --clean
if errorlevel 1 exit /b 1

echo.
echo [OK] Programma pronto in: dist\UniversalVideoDownloader\UniversalVideoDownloader.exe
echo Comprimi tutta la cartella dist\UniversalVideoDownloader per distribuirla (vedi LICENSES.md).
