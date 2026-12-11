"""Panel with the download queue: items waiting, running and finished, with a limit on simultaneous downloads."""
from __future__ import annotations
from typing import Callable, Dict, Optional

from PySide6.QtCore import Qt
from PySide6.QtWidgets import (
    QAbstractItemView, QGroupBox, QHBoxLayout, QHeaderView, QLabel, QProgressBar, QPushButton,
    QSpinBox, QTableWidget, QTableWidgetItem, QVBoxLayout, QWidget,
)

from src.core.download_queue import (
    CANCELLED, DONE, FAILED, FINISHED_STATES, MAX_CONCURRENT_LIMIT, QUEUED, RUNNING,
    DEFAULT_MAX_CONCURRENT, DownloadQueue, QueueItem,
)
from src.models.video_info import DownloadProgress
from src.storage.history_manager import HistoryManager
from src.storage.settings_manager import SettingsManager
from src.ui.worker import DownloadWorker, WorkerTracker

STATUS_LABELS = {QUEUED: "In coda", RUNNING: "In corso", DONE: "Completato", FAILED: "Errore", CANCELLED: "Annullato"}
SETTING_MAX = "max_concurrent_downloads"


class QueuePanel(QGroupBox):
    """Runs queued downloads (each in its own worker) and shows their state."""

    def __init__(
        self,
        history_manager: HistoryManager,
        settings: SettingsManager,
        on_item_finished: Optional[Callable[[], None]] = None,
        parent: QWidget | None = None,
    ):
        super().__init__("5. Coda di download", parent)
        self.history_manager = history_manager
        self.settings = settings
        self.on_item_finished = on_item_finished
        self.queue = DownloadQueue(int(settings.get(SETTING_MAX, DEFAULT_MAX_CONCURRENT)))
        self.workers = WorkerTracker(self)
        self._worker_by_item: Dict[int, DownloadWorker] = {}
        self._item_by_worker: Dict[int, int] = {}
        self._row_of: Dict[int, int] = {}
        self._init_ui()
        self.refresh()

    def _init_ui(self) -> None:
        layout = QVBoxLayout(self)
        layout.setContentsMargins(12, 16, 12, 12)
        layout.setSpacing(8)

        top = QHBoxLayout()
        top.addWidget(QLabel("Download simultanei:"))
        self.spin_max = QSpinBox()
        self.spin_max.setRange(1, MAX_CONCURRENT_LIMIT)
        self.spin_max.setValue(self.queue.max_concurrent)
        self.spin_max.setToolTip("Limita la banda e il carico: gli altri download restano in coda.")
        self.spin_max.valueChanged.connect(self._on_max_changed)
        top.addWidget(self.spin_max)
        top.addStretch()
        self.btn_clear = QPushButton("Pulisci elenco")
        self.btn_clear.setToolTip("Toglie dall'elenco i download già conclusi")
        self.btn_clear.clicked.connect(self._clear_finished)
        top.addWidget(self.btn_clear)
        layout.addLayout(top)

        self.table = QTableWidget(0, 4)
        self.table.setHorizontalHeaderLabels(["Titolo", "Stato", "Avanzamento", ""])
        self.table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self.table.setSelectionMode(QAbstractItemView.NoSelection)
        self.table.verticalHeader().setVisible(False)
        header = self.table.horizontalHeader()
        header.setSectionResizeMode(0, QHeaderView.Stretch)
        header.setSectionResizeMode(1, QHeaderView.Fixed)
        header.setSectionResizeMode(2, QHeaderView.Fixed)
        header.setSectionResizeMode(3, QHeaderView.Fixed)
        self.table.setColumnWidth(1, 100)
        self.table.setColumnWidth(2, 140)
        self.table.setColumnWidth(3, 90)
        self.table.setMinimumHeight(120)
        layout.addWidget(self.table)

    # ---- public API -------------------------------------------------------------------------------------

    def add(self, url: str, format_id: str, kind: str, title: str, platform: str, output_dir: str,
            browser: Optional[str] = None, cookiefile: Optional[str] = None, expected_bytes: Optional[int] = None,
            overwrite: bool = False, name_suffix: str = "") -> QueueItem:
        item = self.queue.add(url, format_id, kind, title, platform, output_dir, browser, cookiefile, expected_bytes,
                              overwrite, name_suffix)
        self.refresh()
        self._pump()
        return item

    def is_busy(self) -> bool:
        return self.queue.has_unfinished() or self.workers.busy()

    def shutdown(self, timeout_ms: int = 10000) -> bool:
        """Cancels everything (queued items at once, running ones through their worker) and waits for the threads."""
        for item_id in self.queue.cancel_all():
            worker = self._worker_by_item.get(item_id)
            if worker is not None:
                worker.cancel()
        self.refresh()
        return self.workers.shutdown(timeout_ms)

    # ---- running ----------------------------------------------------------------------------------------

    def _pump(self) -> None:
        for item in self.queue.start_available():
            self._start(item)
        self.refresh()

    def _start(self, item: QueueItem) -> None:
        worker = DownloadWorker(
            url=item.url, format_id=item.format_id, kind=item.kind, title=item.title, platform=item.platform,
            output_dir=item.output_dir, history_manager=self.history_manager, browser_cookies=item.browser,
            cookiefile=item.cookiefile,
            expected_bytes=item.expected_bytes, overwrite=item.overwrite, name_suffix=item.name_suffix,
        )
        self._worker_by_item[item.id] = worker
        self._item_by_worker[id(worker)] = item.id
        worker.progress.connect(self._on_progress)
        worker.succeeded.connect(self._on_succeeded)
        worker.failed.connect(self._on_failed)
        worker.cancelled.connect(self._on_cancelled)
        self.workers.start(worker)

    def _item_of_sender(self) -> Optional[int]:
        return self._item_by_worker.get(id(self.sender()))

    def _on_progress(self, prog: DownloadProgress) -> None:
        item_id = self._item_of_sender()
        if item_id is None:
            return
        self.queue.update_progress(item_id, max(prog.percent, 0.0), prog.message)
        item = self.queue.get(item_id)
        if item:
            self._update_row(item)

    def _on_succeeded(self, file_path: str) -> None:
        self._finish(DONE, "", file_path)

    def _on_failed(self, message: str) -> None:
        self._finish(FAILED, message)

    def _on_cancelled(self) -> None:
        self._finish(CANCELLED, "Annullato")

    def _finish(self, status: str, message: str, file_path: str = "") -> None:
        item_id = self._item_of_sender()
        if item_id is None:
            return
        self.queue.finish(item_id, status, message, file_path)
        self._worker_by_item.pop(item_id, None)
        if self.on_item_finished:
            self.on_item_finished()
        self._pump()

    def _on_max_changed(self, value: int) -> None:
        self.queue.max_concurrent = value
        self.settings.set(SETTING_MAX, self.queue.max_concurrent)
        self._pump()

    def _cancel_item(self, item_id: int) -> None:
        if self.queue.cancel(item_id):
            worker = self._worker_by_item.get(item_id)
            if worker is not None:
                worker.cancel()
        self.refresh()

    def _clear_finished(self) -> None:
        self.queue.clear_finished()
        self.refresh()

    # ---- table ------------------------------------------------------------------------------------------

    def refresh(self) -> None:
        items = self.queue.items()
        self.table.setRowCount(len(items))
        self._row_of = {}
        for row, item in enumerate(items):
            self._row_of[item.id] = row
            title = QTableWidgetItem(item.title)
            title.setToolTip(f"{item.title}\n{item.url}")
            self.table.setItem(row, 0, title)
            self.table.setItem(row, 1, QTableWidgetItem(STATUS_LABELS.get(item.status, item.status)))
            bar = QProgressBar()
            bar.setRange(0, 100)
            bar.setValue(int(item.percent))
            bar.setTextVisible(True)
            self.table.setCellWidget(row, 2, bar)
            self._set_action_cell(row, item)
            self._style_status(row, item)
            self.table.setRowHeight(row, 34)
        self.btn_clear.setEnabled(any(i.status in FINISHED_STATES for i in items))

    def _set_action_cell(self, row: int, item: QueueItem) -> None:
        if item.status in FINISHED_STATES:
            self.table.removeCellWidget(row, 3)
            return
        btn = QPushButton("Annulla")
        btn.setToolTip("Toglie dalla coda o ferma il download")
        btn.clicked.connect(lambda _=False, i=item.id: self._cancel_item(i))
        self.table.setCellWidget(row, 3, btn)

    def _style_status(self, row: int, item: QueueItem) -> None:
        cell = self.table.item(row, 1)
        if item.status == DONE:
            cell.setForeground(Qt.green)
        elif item.status == FAILED:
            cell.setForeground(Qt.red)
            cell.setToolTip(item.message)
        elif item.status == CANCELLED:
            cell.setForeground(Qt.yellow)

    def _update_row(self, item: QueueItem) -> None:
        row = self._row_of.get(item.id)
        if row is None:
            return
        bar = self.table.cellWidget(row, 2)
        if isinstance(bar, QProgressBar):
            bar.setValue(int(item.percent))
