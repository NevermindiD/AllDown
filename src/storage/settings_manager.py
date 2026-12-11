"""User preferences (folders, last choices) stored as JSON values in a small SQLite table."""
from __future__ import annotations
import json
import logging
import sqlite3
from contextlib import contextmanager
from typing import Any, Optional

from src.config import settings_db_path
from src.storage.sqlite_recovery import init_with_recovery

logger = logging.getLogger(__name__)


class SettingsManager:
    """get/set of simple values by key. A missing or unreadable value yields the default, never an error."""

    def __init__(self, db_path: Optional[str] = None):
        self.db_path = db_path or settings_db_path()
        self.recovered_backup, self.unavailable = init_with_recovery(self.db_path, self._create_table)

    def _create_table(self) -> None:
        with self._connection() as conn:
            conn.execute("PRAGMA journal_mode=WAL")
            conn.execute("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            conn.commit()

    @contextmanager
    def _connection(self):
        conn = sqlite3.connect(self.db_path, timeout=15)
        try:
            yield conn
        finally:
            conn.close()

    def get(self, key: str, default: Any = None) -> Any:
        try:
            with self._connection() as conn:
                row = conn.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
            return json.loads(row[0]) if row else default
        except (sqlite3.Error, ValueError) as ex:
            logger.warning(f"Impostazione '{key}' illeggibile: {ex}")
            return default

    def set(self, key: str, value: Any) -> None:
        try:
            with self._connection() as conn:
                conn.execute(
                    "INSERT INTO settings (key, value) VALUES (?, ?) "
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                    (key, json.dumps(value)),
                )
                conn.commit()
        except sqlite3.Error as ex:
            logger.warning(f"Impostazione '{key}' non salvata: {ex}")
