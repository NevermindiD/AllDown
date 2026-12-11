"""Main window of the Universal Video Downloader desktop application."""
from __future__ import annotations
import os
from PySide6.QtWidgets import (
    QMainWindow, QWidget, QVBoxLayout, QHBoxLayout, QLabel, QTabWidget,
    QStatusBar, QPushButton, QMessageBox, QApplication
)
from PySide6.QtCore import Qt
from PySide6.QtGui import QIcon

from src.ui.download_widget import DownloadWidget
from src.ui.converter_widget import ConverterWidget
from src.ui.worker import UpdateWorker, WorkerTracker
from src.ui.history_widget import HistoryWidget
from src.storage.history_manager import HistoryManager
from src.storage.settings_manager import SettingsManager
from src.core.js_runtime import detect_js_runtime
from src.core import updater
from src.core.media_processor import MediaProcessor


DARK_STYLESHEET = """
QMainWindow {
    background-color: #1E1E1E;
}
QWidget {
    color: #F0F0F0;
    font-size: 13px;
}
QRadioButton {
    color: #E0E0E0;
    font-size: 13px;
    spacing: 8px;
}
QRadioButton::indicator {
    width: 16px;
    height: 16px;
}
QRadioButton::indicator:unchecked {
    border: 2px solid #55555A;
    border-radius: 8px;
    background-color: #2A2A2D;
}
QRadioButton::indicator:checked {
    border: 2px solid #0078D4;
    border-radius: 8px;
    background-color: #0078D4;
}
QTabWidget::pane {
    border: 1px solid #333333;
    background-color: #252526;
    border-radius: 8px;
    margin-top: -1px;
}
QTabBar::tab {
    background-color: #2D2D30;
    color: #AAAAAA;
    padding: 10px 24px;
    font-weight: 600;
    font-size: 13px;
    border-top-left-radius: 6px;
    border-top-right-radius: 6px;
    margin-right: 4px;
}
QTabBar::tab:selected {
    background-color: #0078D4;
    color: #FFFFFF;
}
QTabBar::tab:hover:!selected {
    background-color: #383838;
    color: #FFFFFF;
}
QGroupBox {
    border: 1px solid #3A3A3C;
    border-radius: 8px;
    margin-top: 14px;
    padding-top: 20px;
    padding-bottom: 12px;
    padding-left: 12px;
    padding-right: 12px;
    font-weight: bold;
    color: #00A2ED;
}
QGroupBox::title {
    subcontrol-origin: margin;
    subcontrol-position: top left;
    padding: 0 8px;
    left: 12px;
    background-color: #252526;
    border-radius: 4px;
}
QLineEdit {
    background-color: #2A2A2D;
    border: 1px solid #3E3E42;
    border-radius: 6px;
    padding: 8px 12px;
    color: #FFFFFF;
    selection-background-color: #0078D4;
}
QLineEdit:focus {
    border: 1px solid #0078D4;
    background-color: #303034;
}
QComboBox {
    background-color: #2A2A2D;
    border: 1px solid #3E3E42;
    border-radius: 6px;
    padding: 6px 12px;
    color: #FFFFFF;
}
QComboBox::drop-down {
    border: none;
    width: 24px;
}
QComboBox QAbstractItemView {
    background-color: #252528;
    color: #FFFFFF;
    selection-background-color: #0078D4;
    selection-color: #FFFFFF;
    border: 1px solid #3E3E42;
}
QPushButton {
    background-color: #333337;
    color: #F0F0F0;
    border: 1px solid #454549;
    border-radius: 6px;
    padding: 7px 16px;
    font-weight: 500;
}
QPushButton:hover {
    background-color: #3E3E42;
    border-color: #55555A;
}
QPushButton:pressed {
    background-color: #28282B;
}
QPushButton:disabled {
    background-color: #242426;
    color: #666666;
    border-color: #2E2E32;
}
QPushButton#primaryButton {
    background-color: #0078D4;
    color: #FFFFFF;
    border: none;
    font-weight: bold;
}
QPushButton#primaryButton:hover {
    background-color: #1084D9;
}
QPushButton#primaryButton:pressed {
    background-color: #006CBE;
}
QPushButton#primaryButton:disabled {
    background-color: #1F3F59;
    color: #7A8F9E;
}
QPushButton#dangerButton {
    background-color: #D32F2F;
    color: #FFFFFF;
    border: none;
    font-weight: bold;
}
QPushButton#dangerButton:hover {
    background-color: #E53935;
}
QPushButton#dangerButton:disabled {
    background-color: #4A2222;
    color: #7E5F5F;
}
QProgressBar {
    background-color: #2A2A2D;
    border: 1px solid #3E3E42;
    border-radius: 6px;
    text-align: center;
    color: #FFFFFF;
    font-weight: bold;
    height: 18px;
}
QProgressBar::chunk {
    background-color: #0078D4;
    border-radius: 5px;
}
QTableWidget {
    background-color: #252528;
    border: 1px solid #333333;
    border-radius: 6px;
    gridline-color: #333333;
    color: #E0E0E0;
}
QTableWidget::item {
    padding: 4px 8px;
}
QTableWidget::item:selected {
    background-color: #094771;
}
QHeaderView::section {
    background-color: #1E1E1E;
    color: #CCCCCC;
    padding: 8px;
    border: none;
    border-bottom: 1px solid #333333;
    font-weight: bold;
}
QStatusBar {
    background-color: #1E1E1E;
    color: #888888;
    border-top: 1px solid #2D2D30;
}
QScrollBar:vertical {
    background: #1E1E1E;
    width: 10px;
    margin: 0px;
    border-radius: 5px;
}
QScrollBar::handle:vertical {
    background: #3E3E42;
    min-height: 25px;
    border-radius: 5px;
}
QScrollBar::handle:vertical:hover {
    background: #55555A;
}
QScrollBar::add-line:vertical, QScrollBar::sub-line:vertical {
    height: 0px;
}
QToolTip {
    background-color: #2D2D30;
    color: #FFFFFF;
    border: 1px solid #55555A;
    padding: 6px 10px;
    border-radius: 4px;
    font-size: 12px;
}
"""


class MainWindow(QMainWindow):
    """Main desktop interface for the Universal Video Downloader."""

    def __init__(self):
        super().__init__()
        self.setWindowTitle("Universal Video Downloader")
        self.resize(920, 740)
        self.setMinimumSize(780, 560)

        self.history_manager = HistoryManager()
        self.history_manager.mark_interrupted()
        self.settings = SettingsManager()
        self._update_tracker = WorkerTracker(self)
        self._init_ui()
        self._init_menu()
        self.setStyleSheet(DARK_STYLESHEET)
        self._check_components()
        self._check_js_runtime()
        self._report_recovered_databases()

    def _init_ui(self) -> None:
        central_widget = QWidget()
        self.setCentralWidget(central_widget)
        main_layout = QVBoxLayout(central_widget)
        main_layout.setContentsMargins(16, 16, 16, 16)
        main_layout.setSpacing(12)

        # Top Header Bar
        top_bar = QHBoxLayout()
        app_title = QLabel("Universal Video Downloader")
        app_title.setStyleSheet("font-size: 20px; font-weight: bold; color: #FFFFFF;")
        top_bar.addWidget(app_title)

        top_bar.addStretch()

        self.ffmpeg_badge = QLabel("FFmpeg: Controllo...")
        self.ffmpeg_badge.setStyleSheet(
            "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #333; color: #FFF;"
        )
        top_bar.addWidget(self.ffmpeg_badge)

        self.js_badge = QLabel("JS: Controllo...")
        self.js_badge.setStyleSheet(
            "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #333; color: #FFF;"
        )
        top_bar.addWidget(self.js_badge)

        main_layout.addLayout(top_bar)

        # Tabs
        self.tabs = QTabWidget()

        # Tab 1: Downloader
        self.download_widget = DownloadWidget(
            history_manager=self.history_manager,
            settings=self.settings,
            on_download_completed_callback=self._on_download_completed
        )
        self.tabs.addTab(self.download_widget, "Scarica Video")

        # Tab 2: Convertitore
        self.converter_widget = ConverterWidget(
            history_manager=self.history_manager,
            settings=self.settings,
            on_conversion_completed_callback=self._on_download_completed
        )
        self.tabs.addTab(self.converter_widget, "Convertitore")

        # Tab 3: Cronologia
        self.history_widget = HistoryWidget(self.history_manager)
        self.history_widget.retry_requested.connect(self.retry_download)
        self.history_widget.convert_requested.connect(self.open_converter_with_file)
        self.tabs.addTab(self.history_widget, "Cronologia")

        main_layout.addWidget(self.tabs)

        # Status Bar
        self.status_bar = QStatusBar()
        self.setStatusBar(self.status_bar)
        self.status_bar.showMessage("Pronto")
        self.engine_label = QLabel(f"yt-dlp {updater.running_version()}")
        self.engine_label.setToolTip("Versione del motore di download")
        self.status_bar.addPermanentWidget(self.engine_label)

    def _init_menu(self) -> None:
        tools = self.menuBar().addMenu("Strumenti")
        self.action_update = tools.addAction("Aggiorna motore di download (yt-dlp)...")
        self.action_update.triggered.connect(self.update_engine)

    def update_engine(self) -> None:
        """Updates yt-dlp with pip in the background and reports the old and new version."""
        if updater.is_frozen():
            QMessageBox.information(
                self, "Aggiornamento",
                "Questa è la versione installata come programma: il motore si aggiorna scaricando una nuova versione del programma.",
            )
            return
        if self.download_widget.is_busy() or self.converter_widget.is_busy():
            QMessageBox.information(self, "Operazione in corso", "Aspetta la fine dei download o delle conversioni, poi riprova.")
            return
        self.action_update.setEnabled(False)
        self.status_bar.showMessage("Aggiornamento di yt-dlp in corso...")
        worker = UpdateWorker()
        worker.succeeded.connect(self._on_update_done)
        worker.failed.connect(self._on_update_failed)
        self._update_tracker.start(worker)

    def _on_update_done(self, result) -> None:
        self.action_update.setEnabled(True)
        self.status_bar.showMessage("Pronto")
        if result.changed:
            QMessageBox.information(
                self, "Motore aggiornato",
                f"yt-dlp aggiornato da {result.old_version} a {result.new_version}.\n\nRiavvia il programma per usare la nuova versione.",
            )
        else:
            QMessageBox.information(self, "Motore aggiornato", f"yt-dlp è già all'ultima versione ({result.new_version}).")

    def _on_update_failed(self, message: str) -> None:
        self.action_update.setEnabled(True)
        self.status_bar.showMessage("Pronto")
        QMessageBox.warning(self, "Aggiornamento non riuscito", message)

    def _check_components(self) -> None:
        if MediaProcessor.is_ffmpeg_available():
            self.ffmpeg_badge.setText("FFmpeg: Rilevato (Attivo)")
            self.ffmpeg_badge.setStyleSheet(
                "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #1B5E20; color: #A5D6A7; font-weight: bold;"
            )
        else:
            self.ffmpeg_badge.setText("FFmpeg: Non trovato")
            self.ffmpeg_badge.setStyleSheet(
                "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #B71C1C; color: #FFCDD2; font-weight: bold;"
            )

    def _report_recovered_databases(self) -> None:
        """Tells the user when an unreadable database was set aside and replaced by an empty one."""
        moved = [b for b in (self.history_manager.recovered_backup, self.settings.recovered_backup) if b]
        if self.history_manager.unavailable:
            QMessageBox.warning(
                self, "Cronologia non disponibile",
                "La cronologia non è accessibile in questo momento: i nuovi download non verranno registrati. "
                "Chiudi le altre finestre del programma e riavvialo.",
            )
        if self.settings.unavailable:
            QMessageBox.warning(
                self, "Impostazioni non disponibili",
                "Le impostazioni non sono accessibili in questo momento: le tue scelte non verranno salvate. "
                "Chiudi le altre finestre del programma e riavvialo.",
            )
        if moved:
            QMessageBox.warning(
                self, "Archivio ripristinato",
                "Un file di dati era danneggiato ed è stato sostituito con uno nuovo.\n"
                "Quello vecchio non è stato cancellato:\n\n" + "\n".join(moved),
            )

    def _check_js_runtime(self) -> None:
        found = detect_js_runtime()
        if found:
            self.js_badge.setText(f"JS: {found[0]}")
            self.js_badge.setStyleSheet(
                "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #1B5E20; color: #A5D6A7; font-weight: bold;"
            )
        else:
            self.js_badge.setText("JS: assente")
            self.js_badge.setToolTip(
                "Nessun runtime JavaScript (deno, node, bun). YouTube potrebbe mostrare pochi formati: installa deno o node."
            )
            self.js_badge.setStyleSheet(
                "padding: 4px 10px; border-radius: 4px; font-size: 11px; background-color: #8D6E00; color: #FFF3C4; font-weight: bold;"
            )

    def _ask_close(self) -> bool:
        """Asks whether to cancel the running operation and quit. Returns True to close."""
        box = QMessageBox(self)
        box.setWindowTitle("Operazione in corso")
        box.setIcon(QMessageBox.Warning)
        box.setText("Un download o una conversione è ancora in corso.\n\nChiudendo ora verrà annullato e i file parziali saranno rimossi.")
        btn_close = box.addButton("Annulla e chiudi", QMessageBox.DestructiveRole)
        btn_stay = box.addButton("Resta", QMessageBox.RejectRole)
        box.setDefaultButton(btn_stay)
        box.exec()
        return box.clickedButton() == btn_close

    def closeEvent(self, event) -> None:
        """Never destroys a running QThread: asks, cancels, waits (max 10 s per widget), then closes."""
        if self.download_widget.is_busy() or self.converter_widget.is_busy():
            if not self._ask_close():
                event.ignore()
                return
            QApplication.setOverrideCursor(Qt.WaitCursor)
            try:
                self.status_bar.showMessage("Chiusura in corso: annullamento delle operazioni...")
                self.download_widget.shutdown()
                self.converter_widget.shutdown()
            finally:
                QApplication.restoreOverrideCursor()
        event.accept()

    def _on_download_completed(self) -> None:
        """Auto-refreshes the history tab when a download completes."""
        self.history_widget.load_history()

    def retry_download(self, url: str) -> None:
        """Puts the URL of a failed download back in the Download tab and analyzes it again."""
        if self.download_widget.is_busy():
            QMessageBox.information(self, "Operazione in corso", "Attendi la fine del download o dell'analisi in corso.")
            return
        self.tabs.setCurrentWidget(self.download_widget)
        self.download_widget.url_input.setText(url)
        self.download_widget._start_analysis()

    def open_converter_with_file(self, file_path: str) -> None:
        """Switches to the Converter tab and pre-loads the given file."""
        if file_path and os.path.exists(file_path):
            self.converter_widget.load_file(file_path)
            self.tabs.setCurrentWidget(self.converter_widget)

