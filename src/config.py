"""Per-user folders for data, logs, history and downloads (never relative to the program folder).

Relative-to-__file__ paths break when the app is frozen (PyInstaller unpacks to a temp folder) or installed in a
read-only location. UVD_DATA_DIR overrides everything (used by tests and for portable setups).
"""
from __future__ import annotations
import os
import logging
import shutil
from pathlib import Path

from PySide6.QtCore import QStandardPaths

APP_DIR_NAME = "UniversalVideoDownloader"
DOWNLOADS_DIR_NAME = "Universal Video Downloader"

_PROJECT_ROOT = Path(__file__).resolve().parent.parent  # only used to find the pre-3.1 history database


def _ensure(path: Path) -> str:
    path.mkdir(parents=True, exist_ok=True)
    return str(path)


def _env_override() -> str | None:
    return os.environ.get("UVD_DATA_DIR") or None


def data_dir() -> str:
    override = _env_override()
    if override:
        return _ensure(Path(override))
    base = QStandardPaths.writableLocation(QStandardPaths.GenericDataLocation) or str(Path.home() / ".local" / "share")
    return _ensure(Path(base) / APP_DIR_NAME)


def log_dir() -> str:
    return _ensure(Path(data_dir()) / "logs")


def quarantine_dir() -> str:
    return _ensure(Path(data_dir()) / "quarantine")


def default_download_dir() -> str:
    override = _env_override()
    if override:
        return _ensure(Path(override) / "downloads")
    base = QStandardPaths.writableLocation(QStandardPaths.MoviesLocation) or str(Path.home() / "Videos")
    return _ensure(Path(base) / DOWNLOADS_DIR_NAME)


def migrate_legacy_history(legacy_db: str, new_db: str) -> bool:
    """Copies the old in-project history database to its new place, once. Returns True if it copied."""
    if os.path.exists(new_db) or not os.path.isfile(legacy_db):
        return False
    shutil.copy2(legacy_db, new_db)
    try:
        os.replace(legacy_db, legacy_db + ".migrated")  # so it is never copied again
    except OSError as ex:
        logging.getLogger(__name__).warning(f"Vecchia cronologia non rinominata: {ex}")
    return True


def history_db_path() -> str:
    db = os.path.join(data_dir(), "history.db")
    if not _env_override():
        migrate_legacy_history(str(_PROJECT_ROOT / "logs" / "history.db"), db)
    return db


def settings_db_path() -> str:
    return os.path.join(data_dir(), "settings.db")
