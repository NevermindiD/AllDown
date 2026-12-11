"""Local SQLite database manager for recording download history safely."""
from __future__ import annotations
from contextlib import contextmanager
from datetime import datetime
import logging
import os
import sqlite3
from typing import Any, Dict, List, Optional

from src.config import history_db_path
from src.storage.sqlite_recovery import init_with_recovery
from src.utils.redact import redact_text, redact_url

logger = logging.getLogger(__name__)


# MIGRATIONS[i] takes the database from schema version i to i+1. Append only; never edit an existing entry.
MIGRATIONS = [
    [  # 1: tell downloads from conversions, keep the source file of a conversion, speed up the ordered list
        "ALTER TABLE download_history ADD COLUMN kind TEXT NOT NULL DEFAULT 'download'",
        "ALTER TABLE download_history ADD COLUMN source_path TEXT",
        "CREATE INDEX IF NOT EXISTS idx_history_created_at ON download_history (created_at)",
    ],
]


class HistoryManager:
    """Handles local persistence of download records in SQLite."""

    def __init__(self, db_path: Optional[str] = None):
        if db_path is None:
            self.db_path = history_db_path()
        else:
            self.db_path = db_path
            os.makedirs(os.path.dirname(os.path.abspath(db_path)), exist_ok=True)

        # recovered_backup: set when a corrupt file was replaced; unavailable: error text when the db cannot be used
        self.recovered_backup, self.unavailable = init_with_recovery(self.db_path, self._init_db)

    @contextmanager
    def _get_connection(self):
        conn = sqlite3.connect(self.db_path, timeout=15)
        conn.row_factory = sqlite3.Row
        try:
            yield conn
        finally:
            conn.close()

    def _init_db(self) -> None:
        with self._get_connection() as conn:
            check = conn.execute("PRAGMA quick_check").fetchone()
            if check and check[0] != "ok":
                raise sqlite3.DatabaseError(f"quick_check: {check[0]}")
            conn.execute("PRAGMA journal_mode=WAL")
            # Version 0 layout (the original schema); later changes are migrations, never edits of this statement
            conn.execute("""
                CREATE TABLE IF NOT EXISTS download_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    url TEXT NOT NULL,
                    platform TEXT NOT NULL,
                    format_id TEXT,
                    file_path TEXT,
                    file_size INTEGER DEFAULT 0,
                    status TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    error_message TEXT
                )
            """)
            conn.commit()
            self._migrate(conn)

    def _migrate(self, conn: sqlite3.Connection) -> None:
        """Applies the pending migrations in order; PRAGMA user_version records how many were applied."""
        version = conn.execute("PRAGMA user_version").fetchone()[0]
        conn.isolation_level = None  # manual transactions: DDL would otherwise autocommit step by step
        for index in range(version, len(MIGRATIONS)):
            conn.execute("BEGIN IMMEDIATE")
            try:
                for statement in MIGRATIONS[index]:
                    try:
                        conn.execute(statement)
                    except sqlite3.OperationalError as ex:
                        if "duplicate column name" not in str(ex):
                            raise
                conn.execute(f"PRAGMA user_version = {index + 1}")
                conn.execute("COMMIT")
            except BaseException:
                if conn.in_transaction:
                    conn.execute("ROLLBACK")
                raise

    def add_entry(
        self,
        title: str,
        url: str,
        platform: str,
        format_id: str = "",
        status: str = "in_progress",
        kind: str = "download",
        source_path: Optional[str] = None,
        file_path: Optional[str] = None,
        file_size: int = 0
    ) -> int:
        """Adds a new record ('download' or 'conversion') and returns its ID."""
        now_str = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
        url = redact_url(url)
        try:
            with self._get_connection() as conn:
                cursor = conn.execute("""
                    INSERT INTO download_history (title, url, platform, format_id, status, created_at, kind, source_path, file_path, file_size)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, (title, url, platform, format_id, status, now_str, kind, source_path, file_path, file_size))
                conn.commit()
                return cursor.lastrowid
        except sqlite3.OperationalError as ex:  # a history problem must not fail the download/conversion
            logger.warning(f"Cronologia non scritta: {ex}")
            return -1

    def update_entry(
        self,
        entry_id: int,
        status: str,
        file_path: Optional[str] = None,
        file_size: Optional[int] = None,
        error_message: Optional[str] = None
    ) -> None:
        """Updates the status and details of an existing download record."""
        fields = ["status = ?"]
        values: List[Any] = [status]

        if file_path is not None:
            fields.append("file_path = ?")
            values.append(file_path)
        if file_size is not None:
            fields.append("file_size = ?")
            values.append(file_size)
        if error_message is not None:
            fields.append("error_message = ?")
            values.append(redact_text(error_message))

        values.append(entry_id)

        sql = f"UPDATE download_history SET {', '.join(fields)} WHERE id = ?"
        try:
            with self._get_connection() as conn:
                conn.execute(sql, values)
                conn.commit()
        except sqlite3.OperationalError as ex:
            logger.warning(f"Cronologia non aggiornata: {ex}")

    def count(self) -> int:
        """Total number of records."""
        try:
            with self._get_connection() as conn:
                return conn.execute("SELECT COUNT(*) FROM download_history").fetchone()[0]
        except sqlite3.OperationalError as ex:
            logger.warning(f"Cronologia non letta: {ex}")
            return 0

    def mark_interrupted(self) -> int:
        """Turns records left 'in_progress' by a crash or forced exit into 'interrupted'. Returns how many.

        Call once at startup, before any new download can start.
        """
        try:
            with self._get_connection() as conn:
                cursor = conn.execute(
                    "UPDATE download_history SET status = 'interrupted', error_message = ? WHERE status = 'in_progress'",
                    ("Interrotto: il programma è stato chiuso durante l'operazione",),
                )
                conn.commit()
                return cursor.rowcount
        except sqlite3.OperationalError as ex:
            logger.warning(f"Cronologia non aggiornata all'avvio: {ex}")
            return 0

    def get_history(self, limit: int = 100) -> List[Dict[str, Any]]:
        """Retrieves recent download history ordered by latest first."""
        try:
            with self._get_connection() as conn:
                rows = conn.execute(
                    "SELECT * FROM download_history ORDER BY id DESC LIMIT ?",
                    (limit,)
                ).fetchall()
                return [dict(row) for row in rows]
        except sqlite3.OperationalError as ex:
            logger.warning(f"Cronologia non letta: {ex}")
            return []

    def clear_history(self) -> None:
        """Clears all records in download history."""
        with self._get_connection() as conn:
            conn.execute("DELETE FROM download_history")
            conn.commit()

    def delete_entry(self, entry_id: int) -> None:
        """Deletes a specific history record."""
        with self._get_connection() as conn:
            conn.execute("DELETE FROM download_history WHERE id = ?", (entry_id,))
            conn.commit()
