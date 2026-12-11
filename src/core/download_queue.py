"""Queue of downloads with a limit on how many run at the same time. Pure logic: no Qt, no threads."""
from __future__ import annotations
from dataclasses import dataclass
from typing import List, Optional

QUEUED, RUNNING, DONE, FAILED, CANCELLED = "queued", "running", "done", "failed", "cancelled"
FINISHED_STATES = (DONE, FAILED, CANCELLED)

DEFAULT_MAX_CONCURRENT = 2
MAX_CONCURRENT_LIMIT = 6


@dataclass
class QueueItem:
    id: int
    url: str
    format_id: str
    kind: str
    title: str
    platform: str
    output_dir: str
    browser: Optional[str] = None
    cookiefile: Optional[str] = None
    expected_bytes: Optional[int] = None
    overwrite: bool = False
    name_suffix: str = ""
    status: str = QUEUED
    percent: float = 0.0
    message: str = ""
    file_path: str = ""


class DownloadQueue:
    """Keeps items in insertion order and decides which may start, never more than `max_concurrent` at once."""

    def __init__(self, max_concurrent: int = DEFAULT_MAX_CONCURRENT):
        self._items: List[QueueItem] = []
        self._next_id = 1
        self._max = DEFAULT_MAX_CONCURRENT
        self.max_concurrent = max_concurrent

    @property
    def max_concurrent(self) -> int:
        return self._max

    @max_concurrent.setter
    def max_concurrent(self, value: int) -> None:
        self._max = max(1, min(int(value), MAX_CONCURRENT_LIMIT))

    def add(self, url: str, format_id: str, kind: str, title: str, platform: str, output_dir: str,
            browser: Optional[str] = None, cookiefile: Optional[str] = None, expected_bytes: Optional[int] = None,
            overwrite: bool = False, name_suffix: str = "") -> QueueItem:
        item = QueueItem(self._next_id, url, format_id, kind, title, platform, output_dir, browser, cookiefile,
                         expected_bytes, overwrite, name_suffix)
        self._next_id += 1
        self._items.append(item)
        return item

    def get(self, item_id: int) -> Optional[QueueItem]:
        return next((i for i in self._items if i.id == item_id), None)

    def items(self) -> List[QueueItem]:
        return list(self._items)

    def running_count(self) -> int:
        return sum(1 for i in self._items if i.status == RUNNING)

    def has_unfinished(self) -> bool:
        return any(i.status not in FINISHED_STATES for i in self._items)

    def start_available(self) -> List[QueueItem]:
        """Marks as running (and returns) as many queued items as free slots allow, oldest first."""
        started: List[QueueItem] = []
        for item in self._items:
            if self.running_count() >= self._max:
                break
            if item.status == QUEUED:
                item.status = RUNNING
                started.append(item)
        return started

    def update_progress(self, item_id: int, percent: float, message: str = "") -> None:
        item = self.get(item_id)
        if item and item.status == RUNNING:
            item.percent = percent
            item.message = message

    def finish(self, item_id: int, status: str, message: str = "", file_path: str = "") -> None:
        if status not in FINISHED_STATES:
            raise ValueError(f"not a final state: {status}")
        item = self.get(item_id)
        if item is None or item.status in FINISHED_STATES:
            return
        item.status = status
        item.message = message
        item.file_path = file_path
        if status == DONE:
            item.percent = 100.0

    def cancel(self, item_id: int) -> bool:
        """Cancels a queued item at once (returns False) or asks to stop a running one (returns True).

        For a running item the caller must stop its worker; the final state is set by finish().
        """
        item = self.get(item_id)
        if item is None or item.status in FINISHED_STATES:
            return False
        if item.status == QUEUED:
            self.finish(item_id, CANCELLED, "Annullato prima dell'avvio")
            return False
        return True

    def cancel_all(self) -> List[int]:
        """Cancels every queued item; returns the ids of the running ones, which the caller must stop."""
        running: List[int] = []
        for item in list(self._items):
            if self.cancel(item.id):
                running.append(item.id)
        return running

    def clear_finished(self) -> None:
        self._items = [i for i in self._items if i.status not in FINISHED_STATES]
