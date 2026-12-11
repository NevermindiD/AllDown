"""Main download widget with responsive scrolling, clean spacing, and zero widget clipping."""
from __future__ import annotations
import os
from enum import Enum
from typing import Optional
from PySide6.QtWidgets import (
    QWidget, QVBoxLayout, QHBoxLayout, QLineEdit, QPushButton, QLabel,
    QComboBox, QProgressBar, QFileDialog, QGroupBox, QMessageBox, QFrame,
    QApplication, QScrollArea, QSizePolicy
)
from PySide6.QtCore import Qt, QUrl, QEvent
from PySide6.QtGui import QPixmap, QImage, QKeyEvent
from PySide6.QtNetwork import QNetworkAccessManager, QNetworkRequest, QNetworkReply

from src.config import default_download_dir
from src.ui.dialogs import ask_existing_file
from src.utils.files import find_existing_media, next_name_suffix
from src.utils.opener import open_path
from src.models.video_info import VideoMetadata, DownloadProgress
from src.ui.queue_panel import QueuePanel
from src.ui.worker import AnalysisWorker, DownloadWorker, WorkerTracker
from src.core.media_processor import MediaProcessor
from src.core.security_guard import SecurityGuard
from src.storage.history_manager import HistoryManager
from src.storage.settings_manager import SettingsManager


class PanelState(Enum):
    """What the download panel is doing; every control's enabled state is derived from it."""
    IDLE = "idle"                # nothing analyzed yet (or the URL changed)
    ANALYZING = "analyzing"
    READY = "ready"              # a video is analyzed and can be downloaded
    DOWNLOADING = "downloading"


THUMB_MAX_BYTES = 5 * 1024 * 1024
THUMB_TIMEOUT_MS = 10_000


class DownloadWidget(QWidget):
    """Interactive panel to analyze video links, pick formats, safely link browser cookies and monitor downloads."""

    def __init__(self, history_manager: HistoryManager, settings: SettingsManager, on_download_completed_callback=None, parent: QWidget | None = None):
        super().__init__(parent)
        self.history_manager = history_manager
        self.settings = settings
        self.on_download_completed_callback = on_download_completed_callback

        self.default_download_dir = default_download_dir()

        self.current_metadata: Optional[VideoMetadata] = None
        self._state = PanelState.IDLE
        self._analysis_url = ""
        self._thumb_token = 0
        self._thumb_reply = None
        self.analysis_worker: Optional[AnalysisWorker] = None
        self.download_worker: Optional[DownloadWorker] = None
        self.net_manager = QNetworkAccessManager(self)
        self.workers = WorkerTracker(self)

        self._init_ui()
        self._restore_preferences()
        self._apply_state()

    def _init_ui(self) -> None:
        # Root layout hosting the smooth QScrollArea
        root_layout = QVBoxLayout(self)
        root_layout.setContentsMargins(0, 0, 0, 0)
        root_layout.setSpacing(0)

        scroll_area = QScrollArea()
        scroll_area.setWidgetResizable(True)
        scroll_area.setFrameShape(QFrame.NoFrame)
        scroll_area.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        scroll_area.setStyleSheet("QScrollArea { background: transparent; border: none; }")

        content_widget = QWidget()
        content_widget.setObjectName("downloadContentWidget")
        content_widget.setStyleSheet("#downloadContentWidget { background: transparent; }")

        main_layout = QVBoxLayout(content_widget)
        main_layout.setContentsMargins(18, 14, 18, 18)
        main_layout.setSpacing(14)

        # 1. URL Group
        url_group = QGroupBox("1. Inserisci il collegamento e Autenticazione")
        url_layout = QVBoxLayout(url_group)
        url_layout.setSpacing(10)
        url_layout.setContentsMargins(12, 16, 12, 12)

        input_row = QHBoxLayout()
        input_row.setSpacing(8)
        self.url_input = QLineEdit()
        self.url_input.setPlaceholderText("Incolla qui l'URL del video (YouTube, Zoom, X, Vimeo, TikTok, portali tube, ecc.)...")
        self.url_input.setClearButtonEnabled(True)
        self.url_input.setFixedHeight(36)
        self.url_input.returnPressed.connect(self._handle_enter_action)
        self.url_input.textChanged.connect(self._on_url_text_changed)
        self.url_input.installEventFilter(self)
        input_row.addWidget(self.url_input)

        self.btn_paste = QPushButton("Incolla")
        self.btn_paste.setFixedHeight(36)
        self.btn_paste.clicked.connect(self._paste_clipboard)
        input_row.addWidget(self.btn_paste)

        self.btn_analyze = QPushButton("Analizza")
        self.btn_analyze.setObjectName("primaryButton")
        self.btn_analyze.setFixedHeight(36)
        self.btn_analyze.setToolTip("Analizza il collegamento video (oppure premi Invio)")
        self.btn_analyze.clicked.connect(self._start_analysis)
        input_row.addWidget(self.btn_analyze)

        url_layout.addLayout(input_row)

        # Cookie / Browser selector row
        browser_row = QHBoxLayout()
        browser_row.setSpacing(10)
        browser_label = QLabel("Sessione / Cookie (per video protetti, Instagram, X):")
        browser_label.setStyleSheet("color: #AAAAAA; font-size: 12px;")
        browser_row.addWidget(browser_label)

        self.browser_combo = QComboBox()
        self.browser_combo.setFixedHeight(32)
        self.browser_combo.addItem("Nessuno (Download anonimo standard)", userData=None)
        self.browser_combo.addItem("Mozilla Firefox (Consigliato per Instagram/X)", userData="firefox")
        self.browser_combo.addItem("Google Chrome", userData="chrome")
        self.browser_combo.addItem("Microsoft Edge", userData="edge")
        self.browser_combo.addItem("Brave", userData="brave")
        self.browser_combo.addItem("Opera", userData="opera")
        self.browser_combo.addItem("Vivaldi", userData="vivaldi")
        self.browser_combo.addItem("Carica file cookies.txt...", userData="custom_file")
        self.browser_combo.activated.connect(self._on_browser_changed)
        self.browser_combo.setToolTip(
            "Per video protetti o social come Instagram e X:\n"
            "- Seleziona Mozilla Firefox se hai effettuato il login su Firefox;\n"
            "- Oppure seleziona 'Carica file cookies.txt' per caricare i cookie esportati dal tuo browser."
        )
        browser_row.addWidget(self.browser_combo)

        self.btn_remember_browser = QPushButton("☆ Ricorda scelta: Disattivo")
        self.btn_remember_browser.setCheckable(True)
        self.btn_remember_browser.setFixedHeight(32)
        self.btn_remember_browser.setToolTip(
            "Attiva per memorizzare questo browser/cookie anche ai prossimi avvii del programma.\n"
            "Disattiva se preferisci reimpostare 'Nessuno' a ogni avvio."
        )
        self.btn_remember_browser.toggled.connect(self._on_remember_browser_toggled)
        browser_row.addWidget(self.btn_remember_browser)

        self.btn_cookie_file = QPushButton("Sfoglia cookies.txt...")
        self.btn_cookie_file.setFixedHeight(32)
        self.btn_cookie_file.setVisible(False)
        self.btn_cookie_file.clicked.connect(self._browse_cookie_file)
        browser_row.addWidget(self.btn_cookie_file)

        self.cookie_file_label = QLabel("")
        self.cookie_file_label.setStyleSheet("color: #00A2ED; font-size: 11px;")
        self.cookie_file_label.setVisible(False)
        browser_row.addWidget(self.cookie_file_label)

        browser_row.addStretch()
        url_layout.addLayout(browser_row)

        main_layout.addWidget(url_group)

        # 2. Video Details Card
        self.details_group = QGroupBox("2. Dettagli e Qualità")
        self.details_group.setEnabled(False)
        details_layout = QHBoxLayout(self.details_group)
        details_layout.setSpacing(16)
        details_layout.setContentsMargins(12, 16, 12, 12)

        # Thumbnail
        self.thumb_label = QLabel()
        self.thumb_label.setFixedSize(160, 90)
        self.thumb_label.setAlignment(Qt.AlignCenter)
        self.thumb_label.setStyleSheet("background-color: #2D2D2D; border-radius: 6px; border: 1px solid #444;")
        self.thumb_label.setText("Nessuna\nAnteprima")
        details_layout.addWidget(self.thumb_label)

        # Info & Formats
        info_col = QVBoxLayout()
        info_col.setSpacing(8)
        self.title_label = QLabel("Nessun video analizzato")
        self.title_label.setStyleSheet("font-size: 14px; font-weight: bold; color: #FFFFFF;")
        self.title_label.setWordWrap(True)
        info_col.addWidget(self.title_label)

        self.meta_badges = QLabel("Piattaforma: -- | Durata: -- | Canale: --")
        self.meta_badges.setStyleSheet("color: #AAAAAA; font-size: 12px;")
        info_col.addWidget(self.meta_badges)

        # Format combo
        fmt_row = QHBoxLayout()
        fmt_row.setSpacing(8)
        fmt_label = QLabel("Qualità:")
        fmt_label.setFixedWidth(55)
        fmt_label.setStyleSheet("font-weight: 500;")
        fmt_row.addWidget(fmt_label)

        self.format_combo = QComboBox()
        self.format_combo.setFixedHeight(32)
        self.format_combo.installEventFilter(self)
        fmt_row.addWidget(self.format_combo)
        info_col.addLayout(fmt_row)

        details_layout.addLayout(info_col)
        main_layout.addWidget(self.details_group)

        # 3. Destination folder
        dest_group = QGroupBox("3. Cartella di destinazione")
        dest_layout = QHBoxLayout(dest_group)
        dest_layout.setSpacing(8)
        dest_layout.setContentsMargins(12, 16, 12, 12)

        self.dest_input = QLineEdit(self.default_download_dir)
        self.dest_input.setReadOnly(True)
        self.dest_input.setFixedHeight(34)
        dest_layout.addWidget(self.dest_input)

        self.btn_browse = QPushButton("Sfoglia...")
        self.btn_browse.setFixedHeight(34)
        self.btn_browse.clicked.connect(self._browse_destination)
        dest_layout.addWidget(self.btn_browse)

        self.btn_open_folder = QPushButton("Apri Cartella")
        self.btn_open_folder.setFixedHeight(34)
        self.btn_open_folder.clicked.connect(self._open_current_folder)
        dest_layout.addWidget(self.btn_open_folder)

        main_layout.addWidget(dest_group)

        # 4. Progress & Action (Spacious, well-padded layout with zero overlapping)
        action_group = QGroupBox("4. Download ed Avanzamento")
        action_layout = QVBoxLayout(action_group)
        action_layout.setSpacing(12)
        action_layout.setContentsMargins(14, 18, 14, 16)

        # Security shield status banner
        shield_row = QHBoxLayout()
        self.shield_label = QLabel(SecurityGuard.describe_checks())
        self.shield_label.setStyleSheet("color: #81C784; font-size: 11px; font-weight: 500;")
        shield_row.addWidget(self.shield_label)
        shield_row.addStretch()
        action_layout.addLayout(shield_row)

        # Action Buttons
        btn_row = QHBoxLayout()
        btn_row.setSpacing(12)
        self.btn_download = QPushButton("Avvia Download")
        self.btn_download.setObjectName("primaryButton")
        self.btn_download.setEnabled(False)
        self.btn_download.setFixedHeight(38)
        self.btn_download.setToolTip("Avvia il download sicuro (oppure premi Invio)")
        self.btn_download.clicked.connect(self._start_download)
        self.btn_download.installEventFilter(self)
        btn_row.addWidget(self.btn_download, stretch=2)

        self.btn_queue = QPushButton("Aggiungi alla coda")
        self.btn_queue.setEnabled(False)
        self.btn_queue.setFixedHeight(38)
        self.btn_queue.setToolTip("Mette questo video nella coda: parte quando c'è posto (vedi «Download simultanei»)")
        self.btn_queue.clicked.connect(self._queue_current)
        btn_row.addWidget(self.btn_queue, stretch=2)

        self.btn_cancel = QPushButton("Annulla")
        self.btn_cancel.setObjectName("dangerButton")
        self.btn_cancel.setEnabled(False)
        self.btn_cancel.setFixedHeight(38)
        self.btn_cancel.clicked.connect(self._cancel_download)
        btn_row.addWidget(self.btn_cancel, stretch=1)

        action_layout.addLayout(btn_row)

        # Progress bar
        self.progress_bar = QProgressBar()
        self.progress_bar.setRange(0, 100)
        self.progress_bar.setValue(0)
        self.progress_bar.setFixedHeight(22)
        self.progress_bar.setTextVisible(True)
        action_layout.addWidget(self.progress_bar)

        # Status & Stats Card
        stats_frame = QFrame()
        stats_frame.setStyleSheet(
            "background-color: #262629; border: 1px solid #333336; border-radius: 6px; padding: 6px 12px;"
        )
        stats_layout = QHBoxLayout(stats_frame)
        stats_layout.setContentsMargins(8, 6, 8, 6)

        self.status_msg_label = QLabel("Pronto per l'analisi.")
        self.status_msg_label.setStyleSheet("color: #D4D4D4; font-size: 12px; font-weight: 500;")
        stats_layout.addWidget(self.status_msg_label)

        stats_layout.addStretch()

        self.speed_label = QLabel("-- KB/s")
        self.speed_label.setStyleSheet("color: #4CAF50; font-weight: bold; font-size: 12px; margin-right: 12px;")
        stats_layout.addWidget(self.speed_label)

        self.eta_label = QLabel("Rimanente: --:--")
        self.eta_label.setStyleSheet("color: #AAAAAA; font-size: 12px;")
        stats_layout.addWidget(self.eta_label)

        action_layout.addWidget(stats_frame)
        main_layout.addWidget(action_group)

        self.queue_panel = QueuePanel(self.history_manager, self.settings, on_item_finished=self.on_download_completed_callback)
        main_layout.addWidget(self.queue_panel)

        scroll_area.setWidget(content_widget)
        root_layout.addWidget(scroll_area)

    def _update_remember_button_ui(self, checked: bool) -> None:
        if checked:
            self.btn_remember_browser.setText("★ Ricorda scelta: ATTIVO")
            self.btn_remember_browser.setStyleSheet(
                "QPushButton { background-color: #1B5E20; color: #A5D6A7; font-weight: bold; border: 1px solid #2E7D32; border-radius: 6px; padding: 6px 12px; }"
                "QPushButton:hover { background-color: #2E7D32; color: #FFFFFF; }"
            )
        else:
            self.btn_remember_browser.setText("☆ Ricorda scelta: Disattivo")
            self.btn_remember_browser.setStyleSheet(
                "QPushButton { background-color: #2D2D30; color: #888888; border: 1px solid #444444; border-radius: 6px; padding: 6px 12px; }"
                "QPushButton:hover { background-color: #383838; color: #CCCCCC; }"
            )

    def _on_remember_browser_toggled(self, checked: bool) -> None:
        self.settings.set("remember_browser", checked)
        self._update_remember_button_ui(checked)
        if checked:
            data = self.browser_combo.currentData()
            self.settings.set("browser", data)
        else:
            self.settings.set("browser", None)

    def _restore_preferences(self) -> None:
        saved_dir = self.settings.get("download_dir")
        if saved_dir and os.path.isdir(saved_dir):
            self.dest_input.setText(saved_dir)

        remember = bool(self.settings.get("remember_browser", False))
        self.btn_remember_browser.blockSignals(True)
        self.btn_remember_browser.setChecked(remember)
        self.btn_remember_browser.blockSignals(False)
        self._update_remember_button_ui(remember)

        browser = self.settings.get("browser") if remember else None
        index = self.browser_combo.findData(browser)
        self.browser_combo.blockSignals(True)
        if index >= 0:
            self.browser_combo.setCurrentIndex(index)
        else:
            self.browser_combo.setCurrentIndex(0)
        self.browser_combo.blockSignals(False)

        is_custom = self.browser_combo.currentData() == "custom_file"
        self.btn_cookie_file.setVisible(is_custom)
        self.cookie_file_label.setVisible(is_custom)
        if is_custom:
            saved_cookie = self.settings.get("cookie_file")
            if saved_cookie and os.path.isfile(saved_cookie):
                self.cookie_file_label.setText(os.path.basename(saved_cookie))
                self.cookie_file_label.setToolTip(saved_cookie)

    def _on_browser_changed(self, _index: int) -> None:
        data = self.browser_combo.currentData()
        if self.btn_remember_browser.isChecked():
            self.settings.set("browser", data)
        is_custom = data == "custom_file"
        self.btn_cookie_file.setVisible(is_custom)
        self.cookie_file_label.setVisible(is_custom)
        if is_custom:
            saved_cookie = self.settings.get("cookie_file")
            if saved_cookie and os.path.isfile(saved_cookie):
                self.cookie_file_label.setText(os.path.basename(saved_cookie))
                self.cookie_file_label.setToolTip(saved_cookie)
            else:
                self._browse_cookie_file()

    def _browse_cookie_file(self) -> None:
        path, _ = QFileDialog.getOpenFileName(
            self,
            "Seleziona file cookies.txt",
            "",
            "File cookie (*.txt);;Tutti i file (*.*)"
        )
        if path:
            self.settings.set("cookie_file", path)
            self.cookie_file_label.setText(os.path.basename(path))
            self.cookie_file_label.setToolTip(path)
            self.cookie_file_label.setVisible(True)

    def _get_cookie_options(self) -> tuple[Optional[str], Optional[str]]:
        """Returns (browser_name, cookiefile_path)."""
        data = self.browser_combo.currentData()
        if data == "custom_file":
            cookie_path = self.settings.get("cookie_file")
            return None, (cookie_path if cookie_path and os.path.isfile(cookie_path) else None)
        return data, None

    @property
    def state(self) -> PanelState:
        return self._state

    def _set_state(self, state: PanelState) -> None:
        self._state = state
        self._apply_state()

    def _apply_state(self) -> None:
        """Single place that enables/disables the controls for the current state."""
        st = self._state
        editing = st in (PanelState.IDLE, PanelState.READY)  # the URL and the analysis options may be changed
        self.url_input.setEnabled(editing)
        self.btn_paste.setEnabled(editing)
        self.btn_analyze.setEnabled(editing)
        self.browser_combo.setEnabled(editing)
        self.btn_remember_browser.setEnabled(editing)
        self.btn_cookie_file.setEnabled(editing)
        self.details_group.setEnabled(st in (PanelState.READY, PanelState.DOWNLOADING))
        self.format_combo.setEnabled(st == PanelState.READY)
        self.btn_download.setEnabled(st == PanelState.READY)
        self.btn_queue.setEnabled(st == PanelState.READY)
        self.btn_cancel.setEnabled(st == PanelState.DOWNLOADING)
        self.btn_browse.setEnabled(st != PanelState.DOWNLOADING)

    def is_busy(self) -> bool:
        """True while an analysis, a download or the queue is running."""
        return self.workers.busy() or self.queue_panel.is_busy()

    def shutdown(self, timeout_ms: int = 10000) -> bool:
        """Cancels the running download and waits for every thread (called when the window closes)."""
        if self.download_worker and self.download_worker.isRunning():
            self.download_worker.cancel()
        queue_ended = self.queue_panel.shutdown(timeout_ms)
        return self.workers.shutdown(timeout_ms) and queue_ended

    @staticmethod
    def expected_extension(fmt) -> str:
        """Extension of the file the chosen format will produce (merged video -> mp4, audio extraction -> mp3)."""
        if fmt.kind in ("auto_best", "video"):
            return "mp4"
        if fmt.kind == "audio_extract":
            return "mp3"
        return fmt.ext

    def _ask_existing_download(self, path: str) -> str:
        return ask_existing_file(self, path)

    def _resolve_existing_file(self, fmt):
        """If this video was already downloaded to the chosen folder, asks what to do.

        Returns (overwrite, name_suffix), or None when the user cancels.
        """
        folder = self.dest_input.text()
        existing = find_existing_media(folder, self.current_metadata.id, self.expected_extension(fmt))
        if not existing:
            return False, ""
        choice = self._ask_existing_download(existing)
        if choice == "cancel":
            return None
        if choice == "rename":
            return False, next_name_suffix(folder, self.current_metadata.id)
        return True, ""

    def _queue_current(self) -> None:
        """Adds the analyzed video, with the chosen format and folder, to the download queue."""
        if not self.current_metadata or self._state != PanelState.READY:
            return
        fmt = self.format_combo.currentData()
        resolved = self._resolve_existing_file(fmt)
        if resolved is None:
            return
        overwrite, name_suffix = resolved
        browser, cookiefile = self._get_cookie_options()
        self.queue_panel.add(
            url=self.current_metadata.webpage_url, format_id=fmt.format_id, kind=fmt.kind,
            title=self.current_metadata.title, platform=self.current_metadata.platform,
            output_dir=self.dest_input.text(), browser=browser, cookiefile=cookiefile, expected_bytes=fmt.filesize,
            overwrite=overwrite, name_suffix=name_suffix,
        )
        self.status_msg_label.setText(f"«{self.current_metadata.title}» aggiunto alla coda.")

    def _get_selected_browser(self) -> Optional[str]:
        return self.browser_combo.currentData()

    def _paste_clipboard(self) -> None:
        clipboard = QApplication.clipboard()
        text = clipboard.text()
        if text:
            self.url_input.setText(text.strip())

    def _browse_destination(self) -> None:
        chosen = QFileDialog.getExistingDirectory(
            self,
            "Seleziona cartella di destinazione",
            self.dest_input.text()
        )
        if chosen:
            self.dest_input.setText(chosen)
            self.settings.set("download_dir", chosen)

    def _open_current_folder(self) -> None:
        target = self.dest_input.text()
        if os.path.exists(target):
            open_path(target)

    def eventFilter(self, obj, event: QEvent) -> bool:
        if event.type() == QEvent.KeyPress and isinstance(event, QKeyEvent):
            if event.key() in (Qt.Key_Return, Qt.Key_Enter):
                # If combo popup list is currently opened, allow selecting the item with Enter
                if obj == self.format_combo and hasattr(self.format_combo, "view") and self.format_combo.view().isVisible():
                    return super().eventFilter(obj, event)
                focused = QApplication.focusWidget()
                if focused in (self.btn_cancel, self.btn_paste):
                    return super().eventFilter(obj, event)
                self._handle_enter_action()
                return True
        return super().eventFilter(obj, event)

    def keyPressEvent(self, event: QKeyEvent) -> None:
        if event.key() in (Qt.Key_Return, Qt.Key_Enter):
            focused = QApplication.focusWidget()
            if focused in (self.btn_cancel, self.btn_paste):
                super().keyPressEvent(event)
                return
            self._handle_enter_action()
            event.accept()
            return
        super().keyPressEvent(event)

    def _handle_enter_action(self) -> None:
        """Triggered by Enter key: initially analyzes the URL, and once ready, triggers download."""
        if self.download_worker and self.download_worker.isRunning():
            return
        if self.analysis_worker and self.analysis_worker.isRunning():
            return

        url = self.url_input.text().strip()
        if not url:
            self._start_analysis()
            return

        # Already analyzed for exactly this URL: Enter downloads; otherwise it analyzes
        if (
            self._state == PanelState.READY
            and self.current_metadata is not None
            and url == self.current_metadata.webpage_url
        ):
            self._start_download()
        else:
            self._start_analysis()

    def _on_url_text_changed(self, text: str) -> None:
        """Resets analyzed state if user edits or changes the URL."""
        clean = text.strip()
        if self.current_metadata and clean != self.current_metadata.webpage_url:
            self._reset_preview()
            self._set_state(PanelState.IDLE)
            self.status_msg_label.setText("Nuovo collegamento inserito. Premi Invio per analizzare.")

    def _start_analysis(self) -> None:
        url = self.url_input.text().strip()
        if not url:
            QMessageBox.warning(self, "Attenzione", "Inserisci l'URL del video prima di avviare l'analisi.")
            return

        if self.analysis_worker and self.analysis_worker.isRunning():
            return

        browser, cookiefile = self._get_cookie_options()

        self._analysis_url = url
        self._reset_preview()
        self._set_state(PanelState.ANALYZING)
        self.status_msg_label.setText("Analisi del collegamento in corso...")
        self.progress_bar.setValue(0)

        self.analysis_worker = AnalysisWorker(url, browser_cookies=browser, cookiefile=cookiefile)
        self.analysis_worker.succeeded.connect(self._on_analysis_success)
        self.analysis_worker.failed.connect(self._on_analysis_error)
        self.workers.start(self.analysis_worker)

    def _reset_preview(self) -> None:
        """Clears the video card (title, badges, thumbnail, formats)."""
        self._cancel_thumbnail()
        self.current_metadata = None
        self.title_label.setText("Nessun video analizzato")
        self.meta_badges.setText("Piattaforma: -- | Durata: -- | Canale: --")
        self.thumb_label.clear()
        self.thumb_label.setText("Nessuna\nAnteprima")
        self.format_combo.clear()

    def _on_analysis_success(self, metadata: VideoMetadata) -> None:
        if metadata.webpage_url != self.url_input.text().strip():
            # The URL changed while the analysis ran: this result belongs to another video
            self._set_state(PanelState.IDLE)
            return
        self.current_metadata = metadata

        self.title_label.setText(metadata.title)
        uploader_str = metadata.uploader or "Sconosciuto"
        self.meta_badges.setText(
            f"Piattaforma: {metadata.platform}  |  Durata: {metadata.duration_formatted}  |  Canale: {uploader_str}"
        )

        # Populate format combo
        self.format_combo.clear()
        for fmt in metadata.formats:
            self.format_combo.addItem(fmt.display_name, userData=fmt)

        # Load thumbnail asynchronously if available
        if metadata.thumbnail_url:
            self._load_thumbnail(metadata.thumbnail_url)
        else:
            self.thumb_label.setText("Nessuna\nAnteprima")

        self._set_state(PanelState.READY)
        self.btn_download.setFocus()
        self.status_msg_label.setText(
            f"Analisi completata ({len(metadata.formats)} formati). Premi Invio per scaricare!"
        )

    @staticmethod
    def is_loadable_thumbnail_url(url: str) -> bool:
        """Only plain http(s) images are fetched: never file:, ftp: or other schemes an extractor might return."""
        return QUrl(url).scheme().lower() in ("http", "https")

    def _load_thumbnail(self, url: str) -> None:
        if not self.is_loadable_thumbnail_url(url):
            self.thumb_label.setText("Nessuna\nAnteprima")
            return
        self._cancel_thumbnail()
        request = QNetworkRequest(QUrl(url))
        request.setTransferTimeout(THUMB_TIMEOUT_MS)
        reply = self.net_manager.get(request)
        self._thumb_reply = reply
        token = self._thumb_token
        reply.downloadProgress.connect(lambda received, total, r=reply: self._limit_thumbnail(r, received, total))
        reply.finished.connect(lambda r=reply, t=token: self._on_thumbnail_loaded(r, t))

    def _cancel_thumbnail(self) -> None:
        """Invalidates any thumbnail request in flight: a late answer must never overwrite a newer video's image."""
        self._thumb_token += 1
        if self._thumb_reply is not None:
            try:
                self._thumb_reply.abort()
            except RuntimeError:
                pass  # the reply was already deleted
            self._thumb_reply = None

    @staticmethod
    def _limit_thumbnail(reply, received: int, total: int) -> None:
        """Aborts a thumbnail download that is (or announces to be) larger than THUMB_MAX_BYTES."""
        if received > THUMB_MAX_BYTES or total > THUMB_MAX_BYTES:
            reply.abort()

    def _on_thumbnail_loaded(self, reply: QNetworkReply, token: int) -> None:
        if token != self._thumb_token:
            reply.deleteLater()
            return
        self._thumb_reply = None
        if reply.error() == QNetworkReply.NoError:
            img_data = reply.readAll()
            img = QImage()
            if img.loadFromData(img_data):
                pixmap = QPixmap.fromImage(img)
                scaled = pixmap.scaled(
                    self.thumb_label.size(),
                    Qt.KeepAspectRatio,
                    Qt.SmoothTransformation
                )
                self.thumb_label.setPixmap(scaled)
        reply.deleteLater()

    def _on_analysis_error(self, err_msg: str) -> None:
        self._set_state(PanelState.IDLE)
        self.status_msg_label.setText("Errore durante l'analisi.")
        QMessageBox.critical(self, "Errore di Analisi", err_msg)

    def _start_download(self) -> None:
        if not self.current_metadata or self._state != PanelState.READY:
            return
        if self.download_worker and self.download_worker.isRunning():
            return

        selected_format = self.format_combo.currentData()
        resolved = self._resolve_existing_file(selected_format)
        if resolved is None:
            return
        overwrite, name_suffix = resolved
        output_dir = self.dest_input.text()
        browser, cookiefile = self._get_cookie_options()

        self._set_state(PanelState.DOWNLOADING)
        self.progress_bar.setValue(0)
        self.status_msg_label.setText("Avvio del download e controllo sicurezza...")

        self.download_worker = DownloadWorker(
            url=self.current_metadata.webpage_url,
            format_id=selected_format.format_id,
            kind=selected_format.kind,
            title=self.current_metadata.title,
            platform=self.current_metadata.platform,
            output_dir=output_dir,
            history_manager=self.history_manager,
            browser_cookies=browser,
            cookiefile=cookiefile,
            expected_bytes=selected_format.filesize,
            overwrite=overwrite,
            name_suffix=name_suffix,
        )
        self.download_worker.progress.connect(self._on_download_progress)
        self.download_worker.succeeded.connect(self._on_download_finished)
        self.download_worker.failed.connect(self._on_download_error)
        self.download_worker.cancelled.connect(self._on_download_cancelled)
        self.workers.start(self.download_worker)

    def _on_download_progress(self, prog: DownloadProgress) -> None:
        if prog.percent < 0:
            self.progress_bar.setRange(0, 0)  # indeterminate: total size unknown
        else:
            if self.progress_bar.maximum() == 0:
                self.progress_bar.setRange(0, 100)
            self.progress_bar.setValue(int(prog.percent))
        self.speed_label.setText(prog.speed_formatted)
        self.eta_label.setText(f"Rimanente: {prog.eta_formatted}")
        self.status_msg_label.setText(prog.message or f"Scaricamento in corso: {prog.percent:.1f}%")

    def _on_download_finished(self, file_path: str) -> None:
        self._reset_download_ui()
        self.progress_bar.setRange(0, 100)
        self.progress_bar.setValue(100)
        self.status_msg_label.setText("Download completato e controllato.")
        self.speed_label.setText("Fatto")
        self.eta_label.setText("Rimanente: 00:00")

        if self.on_download_completed_callback:
            self.on_download_completed_callback()

        msg_box = QMessageBox(self)
        msg_box.setWindowTitle("Download Completato")
        msg_box.setIcon(QMessageBox.Information)
        msg_box.setText(
            f"Il file è stato scaricato e controllato (tipo di file e leggibilità):\n\n{file_path}\n\nVuoi aprire il file adesso?"
        )

        btn_ok = msg_box.addButton("OK", QMessageBox.RejectRole)
        btn_apri = msg_box.addButton("Apri", QMessageBox.ActionRole)
        btn_apri.setObjectName("primaryButton")
        btn_apri.setMinimumWidth(80)
        btn_ok.setMinimumWidth(80)

        msg_box.setDefaultButton(btn_apri)
        msg_box.exec()

        if msg_box.clickedButton() == btn_apri:
            if os.path.exists(file_path):
                open_path(file_path)

    def _on_download_error(self, err_msg: str) -> None:
        self._reset_download_ui()
        self.status_msg_label.setText("Download fallito o bloccato.")
        self.speed_label.setText("--")
        self.eta_label.setText("Rimanente: --:--")

        if "SICUREZZA" in err_msg.upper():
            QMessageBox.critical(
                self,
                "Blocco di Sicurezza",
                f"Attenzione! Il sistema di protezione ha bloccato e rimosso il file:\n\n{err_msg}"
            )
        else:
            QMessageBox.critical(self, "Errore di Download", err_msg)

    def _cancel_download(self) -> None:
        if self.download_worker and self.download_worker.isRunning():
            self.status_msg_label.setText("Annullamento in corso...")
            self.download_worker.cancel()

    def _on_download_cancelled(self) -> None:
        self._reset_download_ui()
        self.status_msg_label.setText("Download annullato.")
        self.progress_bar.setValue(0)
        self.speed_label.setText("--")
        self.eta_label.setText("Rimanente: --:--")
        QMessageBox.information(self, "Annullato", "Il download è stato annullato e i file temporanei sono stati rimossi.")

    def _reset_download_ui(self) -> None:
        self.progress_bar.setRange(0, 100)
        self._set_state(PanelState.READY if self.current_metadata else PanelState.IDLE)
