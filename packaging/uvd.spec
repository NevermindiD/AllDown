# PyInstaller spec for Universal Video Downloader (folder build, "onedir": required by the Qt LGPL, see LICENSES.md).
# Build:  pyinstaller packaging/uvd.spec --noconfirm --clean      (Windows: scripts/build_windows.bat)
# Output: dist/UniversalVideoDownloader/UniversalVideoDownloader[.exe]
#
# NOT TESTED YET: written without PyInstaller installed (package awaiting approval, docs/PROGRESS.md task 8.4).
import os

import imageio_ffmpeg

ROOT = os.path.abspath(os.path.join(SPECPATH, ".."))

a = Analysis(
    [os.path.join(ROOT, "app.py")],
    pathex=[ROOT],
    # FFmpeg from imageio-ffmpeg: found at run time by MediaProcessor.get_ffmpeg_path() (step 3 of its search)
    binaries=[(imageio_ffmpeg.get_ffmpeg_exe(), "imageio_ffmpeg/binaries")],
    datas=[],
    # yt-dlp loads its extractors by name; the PyInstaller hook for it ships with pyinstaller-hooks-contrib
    hiddenimports=["yt_dlp", "imageio_ffmpeg"],
    excludes=["PySide6.QtWebEngineCore", "PySide6.QtWebEngineWidgets", "PySide6.Qt3DCore", "PySide6.QtQuick"],
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz,
    a.scripts,
    [],
    exclude_binaries=True,  # onedir: libraries stay as separate files the user can replace (LGPL)
    name="UniversalVideoDownloader",
    console=False,
)
coll = COLLECT(exe, a.binaries, a.datas, strip=False, upx=False, name="UniversalVideoDownloader")
