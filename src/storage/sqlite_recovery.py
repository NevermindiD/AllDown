"""Moves an unreadable SQLite file aside so the app can start with a fresh one (nothing is deleted)."""
from __future__ import annotations
import logging
import os
from datetime import datetime
import sqlite3
from typing import Callable, Optional, Tuple

logger = logging.getLogger(__name__)


def set_aside_corrupt_db(db_path: str) -> Optional[str]:
    """Renames `db_path` to `<db_path>.corrupt-<timestamp>`. Returns the new path (None if there was no file)."""
    if not os.path.exists(db_path):
        return None
    backup = f"{db_path}.corrupt-{datetime.now().strftime('%Y%m%d-%H%M%S')}"
    n = 1
    while os.path.exists(backup):
        backup = f"{db_path}.corrupt-{datetime.now().strftime('%Y%m%d-%H%M%S')}-{n}"
        n += 1
    for suffix in ("-wal", "-shm", ""):  # sidecars first, so a stale WAL never meets a new main file
        if os.path.exists(db_path + suffix):
            os.replace(db_path + suffix, backup + suffix)  # PermissionError handled by init_with_recovery
    logger.error(f"Database illeggibile spostato in {backup}")
    return backup


def _is_corrupt(ex: sqlite3.DatabaseError) -> bool:
    """True only for real corruption; locked/readonly/unable-to-open/disk-I/O errors are not."""
    msg = str(ex).lower()
    return "not a database" in msg or "malformed" in msg or msg.startswith("quick_check")


def init_with_recovery(db_path: str, init: Callable[[], None]) -> Tuple[Optional[str], Optional[str]]:
    """Runs `init`; if the file is truly corrupt, moves it aside and runs `init` again.

    Returns (backup, unavailable): the backup path if a file was moved, and the error text if the
    database cannot be used (locked, readonly, unmovable...). Never raises, so the app still starts.
    """
    backup = None
    try:
        try:
            init()
            return None, None
        except sqlite3.DatabaseError as ex:
            if not _is_corrupt(ex):
                raise
            backup = set_aside_corrupt_db(db_path)
        init()
        return backup, None
    except (sqlite3.DatabaseError, OSError) as ex:
        logger.warning(f"Database {db_path} non utilizzabile (non spostato se non corrotto): {ex}")
        return backup, str(ex)
