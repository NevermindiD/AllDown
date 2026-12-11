"""History widget to view, open, and manage downloaded video records."""
from __future__ import annotations
import os
from PySide6.QtWidgets import (
    QWidget, QVBoxLayout, QHBoxLayout, QTableWidget, QTableWidgetItem,
    QPushButton, QHeaderView, QLabel, QMessageBox, QAbstractItemView
)
from PySide6.QtCore import Qt, Signal
from PySide6.QtGui import QColor

from src.config import default_download_dir
from src.utils.opener import open_path
from src.storage.history_manager import HistoryManager
from src.utils.formatting import format_size


class HistoryWidget(QWidget):
    """Displays previous downloads recorded in SQLite."""

    PAGE_SIZE = 100

    retry_requested = Signal(str)    # URL of a failed/cancelled/interrupted download to try again
    convert_requested = Signal(str)  # path of a finished file to open in the converter

    def __init__(self, history_manager: HistoryManager, parent: QWidget | None = None):
        super().__init__(parent)
        self.history_manager = history_manager
        self._limit = self.PAGE_SIZE
        self._init_ui()
        self.load_history()

    def _init_ui(self) -> None:
        layout = QVBoxLayout(self)
        layout.setContentsMargins(18, 16, 18, 16)
        layout.setSpacing(12)

        # Header bar with guaranteed spacing and fixed button sizes
        header_layout = QHBoxLayout()
        header_layout.setContentsMargins(2, 0, 2, 8)
        header_layout.setSpacing(14)

        title_label = QLabel("Cronologia Download")
        title_label.setStyleSheet("font-size: 17px; font-weight: bold; color: #FFFFFF;")
        header_layout.addWidget(title_label)

        header_layout.addStretch()

        self.btn_refresh = QPushButton("🔄 Aggiorna")
        self.btn_refresh.setFixedSize(115, 36)
        self.btn_refresh.setToolTip("Ricarica l'elenco della cronologia")
        self.btn_refresh.setStyleSheet("font-size: 13px; font-weight: 500; padding: 4px 8px;")
        self.btn_refresh.clicked.connect(self.load_history)
        header_layout.addWidget(self.btn_refresh)

        self.btn_clear = QPushButton("🗑️ Svuota Cronologia")
        self.btn_clear.setFixedSize(175, 36)
        self.btn_clear.setObjectName("dangerButton")
        self.btn_clear.setToolTip("Cancella tutti gli elementi dalla cronologia")
        self.btn_clear.setStyleSheet("font-size: 13px; font-weight: 500; padding: 4px 8px;")
        self.btn_clear.clicked.connect(self._confirm_clear_history)
        header_layout.addWidget(self.btn_clear)

        layout.addLayout(header_layout)

        # Table
        self.table = QTableWidget()
        self.table.setColumnCount(7)
        self.table.setHorizontalHeaderLabels([
            "ID", "Data", "Titolo & Nome File", "Piattaforma", "Dimensione", "Stato", "Azioni"
        ])
        self.table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self.table.setSelectionBehavior(QAbstractItemView.SelectRows)
        self.table.verticalHeader().setVisible(False)
        self.table.setShowGrid(True)
        self.table.setAlternatingRowColors(True)
        self.table.setWordWrap(True)

        header = self.table.horizontalHeader()
        header.setStretchLastSection(False)
        header.setSectionResizeMode(0, QHeaderView.Interactive)
        header.setSectionResizeMode(1, QHeaderView.Interactive)
        header.setSectionResizeMode(2, QHeaderView.Stretch)
        header.setSectionResizeMode(3, QHeaderView.Interactive)
        header.setSectionResizeMode(4, QHeaderView.Interactive)
        header.setSectionResizeMode(5, QHeaderView.Interactive)
        header.setSectionResizeMode(6, QHeaderView.Fixed)

        self.table.setColumnWidth(0, 48)
        self.table.setColumnWidth(1, 140)
        self.table.setColumnWidth(3, 110)
        self.table.setColumnWidth(4, 90)
        self.table.setColumnWidth(5, 105)
        self.table.setColumnWidth(6, 190)

        layout.addWidget(self.table)

        footer = QHBoxLayout()
        self.count_label = QLabel("")
        self.count_label.setStyleSheet("color: #AAAAAA; font-size: 12px;")
        footer.addWidget(self.count_label)
        footer.addStretch()
        self.btn_more = QPushButton("Mostra altri")
        self.btn_more.clicked.connect(self._show_more)
        footer.addWidget(self.btn_more)
        layout.addLayout(footer)

    def load_history(self) -> None:
        """Fetches latest records from SQLite and populates the table."""
        records = self.history_manager.get_history(limit=self._limit)
        total = self.history_manager.count()
        self.count_label.setText(f"Mostrati {len(records)} di {total}")
        self.btn_more.setVisible(total > len(records))
        self.table.setRowCount(len(records))

        for row, rec in enumerate(records):
            # ID
            id_item = QTableWidgetItem(str(rec["id"]))
            id_item.setTextAlignment(Qt.AlignCenter)
            self.table.setItem(row, 0, id_item)

            # Date
            date_item = QTableWidgetItem(str(rec["created_at"]))
            date_item.setTextAlignment(Qt.AlignCenter)
            self.table.setItem(row, 1, date_item)

            # Title & Full Filename
            file_path = rec.get("file_path") or ""
            filename = os.path.basename(file_path) if file_path else ""
            title = rec.get("title") or "Video senza titolo"

            if filename and filename.lower() != title.lower():
                display_text = f"{title}\n📁 {filename}"
            else:
                display_text = title

            title_item = QTableWidgetItem(display_text)
            origin = f"Sorgente: {rec.get('source_path') or ''}" if rec.get("kind") == "conversion" else f"URL: {rec.get('url', '')}"
            title_item.setToolTip(f"Titolo: {title}\nFile: {file_path}\n{origin}")
            self.table.setItem(row, 2, title_item)

            # Platform
            plat_item = QTableWidgetItem(rec["platform"])
            plat_item.setTextAlignment(Qt.AlignCenter)
            self.table.setItem(row, 3, plat_item)

            # File size
            size_bytes = rec.get("file_size") or 0
            size_str = format_size(size_bytes) if size_bytes > 0 else "--"
            size_item = QTableWidgetItem(size_str)
            size_item.setTextAlignment(Qt.AlignRight | Qt.AlignVCenter)
            self.table.setItem(row, 4, size_item)

            # Status
            status = rec["status"]
            status_item = QTableWidgetItem(self._status_label(status))
            status_item.setTextAlignment(Qt.AlignCenter)
            if status == "completed":
                status_item.setForeground(QColor("#4CAF50"))  # Green
            elif status == "failed":
                status_item.setForeground(QColor("#F44336"))  # Red
                if rec.get("error_message"):
                    status_item.setToolTip(rec["error_message"])
            elif status == "blocked":
                status_item.setForeground(QColor("#FF5722"))
                if rec.get("error_message"):
                    status_item.setToolTip(rec["error_message"])
            elif status == "interrupted":
                status_item.setForeground(QColor("#FF9800"))
                if rec.get("error_message"):
                    status_item.setToolTip(rec["error_message"])
            elif status == "cancelled":
                status_item.setForeground(QColor("#FF9800"))  # Orange
            else:
                status_item.setForeground(QColor("#2196F3"))  # Blue
            self.table.setItem(row, 5, status_item)

            # Actions button container: 3 small compact buttons in strict horizontal row
            actions_widget = QWidget()
            actions_layout = QHBoxLayout(actions_widget)
            actions_layout.setContentsMargins(4, 2, 4, 2)
            actions_layout.setSpacing(4)
            actions_layout.setAlignment(Qt.AlignCenter)

            # 1. Play / Open file
            btn_open = QPushButton("▶")
            btn_open.setToolTip("Apri e riproduci il video")
            btn_open.setFixedSize(28, 26)
            btn_open.setStyleSheet(
                "QPushButton { font-size: 11px; font-weight: bold; color: #81C784; background-color: #2D332D; border: 1px solid #3E5E42; border-radius: 4px; padding: 0px; } "
                "QPushButton:hover { background-color: #384A38; border-color: #4CAF50; }"
            )
            btn_open.clicked.connect(lambda _, fp=file_path: self._open_file(fp))
            actions_layout.addWidget(btn_open)

            # 2. Open containing folder
            btn_folder = QPushButton("📁")
            btn_folder.setToolTip("Apri cartella contenitore (Esplora file)")
            btn_folder.setFixedSize(28, 26)
            btn_folder.setStyleSheet(
                "QPushButton { font-size: 12px; color: #FFD54F; background-color: #333128; border: 1px solid #5E563E; border-radius: 4px; padding: 0px; } "
                "QPushButton:hover { background-color: #4A4430; border-color: #FFCA28; }"
            )
            btn_folder.clicked.connect(lambda _, fp=file_path: self._open_folder(fp))
            actions_layout.addWidget(btn_folder)

            # Retry a download that did not finish
            if rec["status"] in ("failed", "cancelled", "interrupted") and rec.get("kind", "download") == "download" and rec.get("url"):
                btn_retry = self._action_button("↻", "Riprova questo download", "#64B5F6", "#28303A", "#3E4E5E", "#303E4A", "#2196F3")
                btn_retry.clicked.connect(lambda _, u=rec["url"]: self.retry_requested.emit(u))
                actions_layout.addWidget(btn_retry)

            # Send a finished file to the converter
            if rec["status"] == "completed" and file_path and os.path.isfile(file_path):
                btn_convert = self._action_button("⇄", "Converti questo file", "#CE93D8", "#33283A", "#5E3E6E", "#40304A", "#AB47BC")
                btn_convert.clicked.connect(lambda _, fp=file_path: self.convert_requested.emit(fp))
                actions_layout.addWidget(btn_convert)

            # 3. Delete from history (with confirmation)
            btn_del = QPushButton("✕")
            btn_del.setToolTip("Elimina dalla cronologia")
            btn_del.setFixedSize(28, 26)
            btn_del.setStyleSheet(
                "QPushButton { font-size: 12px; font-weight: bold; color: #E57373; background-color: #332828; border: 1px solid #5E3E3E; border-radius: 4px; padding: 0px; } "
                "QPushButton:hover { background-color: #4A3030; border-color: #F44336; }"
            )
            btn_del.clicked.connect(lambda _, eid=rec["id"], t=title: self._delete_entry(eid, t))
            actions_layout.addWidget(btn_del)

            self.table.setCellWidget(row, 6, actions_widget)

            # Set ample row height for title + filename
            self.table.setRowHeight(row, 54)

    @staticmethod
    def _action_button(text: str, tooltip: str, fg: str, bg: str, border: str, hover_bg: str, hover_border: str) -> QPushButton:
        btn = QPushButton(text)
        btn.setToolTip(tooltip)
        btn.setFixedSize(28, 26)
        btn.setStyleSheet(
            f"QPushButton {{ font-size: 12px; font-weight: bold; color: {fg}; background-color: {bg}; "
            f"border: 1px solid {border}; border-radius: 4px; padding: 0px; }} "
            f"QPushButton:hover {{ background-color: {hover_bg}; border-color: {hover_border}; }}"
        )
        return btn

    def _show_more(self) -> None:
        self._limit += self.PAGE_SIZE
        self.load_history()

    def _status_label(self, status: str) -> str:
        mapping = {
            "completed": "Completato",
            "failed": "Errore",
            "cancelled": "Annullato",
            "blocked": "Bloccato",
            "interrupted": "Interrotto",
            "in_progress": "In corso",
        }
        return mapping.get(status, status)

    def _open_file(self, file_path: str) -> None:
        if file_path and os.path.exists(file_path):
            open_path(file_path)
        else:
            QMessageBox.information(
                self,
                "File non trovato",
                f"Il file non è presente nel percorso:\n\n{file_path or 'Percorso non registrato'}\n\nPotrebbe essere stato spostato o cancellato."
            )

    def _open_folder(self, file_path: str) -> None:
        if file_path:
            folder = os.path.dirname(os.path.abspath(file_path))
            if os.path.exists(folder):
                open_path(folder)
                return

        # Fallback: open default downloads directory
        default_dir = default_download_dir()
        if os.path.exists(default_dir):
            open_path(default_dir)

    def _delete_entry(self, entry_id: int, title: str = "") -> None:
        msg_box = QMessageBox(self)
        msg_box.setWindowTitle("Conferma Eliminazione")
        msg_box.setIcon(QMessageBox.Question)
        msg_box.setText(f"Sei sicuro di voler rimuovere questo elemento dalla cronologia?\n\n\"{title}\"")

        btn_si = msg_box.addButton("Sì", QMessageBox.YesRole)
        btn_no = msg_box.addButton("No", QMessageBox.NoRole)
        btn_si.setObjectName("dangerButton")
        btn_si.setMinimumWidth(75)
        btn_no.setMinimumWidth(75)

        msg_box.setDefaultButton(btn_no)
        msg_box.exec()

        if msg_box.clickedButton() == btn_si:
            self.history_manager.delete_entry(entry_id)
            self.load_history()

    def _confirm_clear_history(self) -> None:
        msg_box = QMessageBox(self)
        msg_box.setWindowTitle("Svuota Cronologia")
        msg_box.setIcon(QMessageBox.Question)
        msg_box.setText("Sei sicuro di voler cancellare tutta la cronologia dei download?")

        btn_si = msg_box.addButton("Sì", QMessageBox.YesRole)
        btn_no = msg_box.addButton("No", QMessageBox.NoRole)
        btn_si.setObjectName("dangerButton")
        btn_si.setMinimumWidth(75)
        btn_no.setMinimumWidth(75)

        msg_box.setDefaultButton(btn_no)
        msg_box.exec()

        if msg_box.clickedButton() == btn_si:
            self.history_manager.clear_history()
            self.load_history()
