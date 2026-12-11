"""Converter widget for converting media files (e.g. MP4 to MP3, video container changes, audio extraction)."""
from __future__ import annotations
import os
from typing import Optional, Callable
from PySide6.QtWidgets import (
    QWidget, QVBoxLayout, QHBoxLayout, QLineEdit, QPushButton, QLabel,
    QComboBox, QProgressBar, QFileDialog, QGroupBox, QMessageBox, QFrame,
    QApplication, QScrollArea, QSizePolicy, QRadioButton, QButtonGroup
)
from PySide6.QtCore import Qt, QEvent
from PySide6.QtGui import QKeyEvent, QDragEnterEvent, QDropEvent

from src.config import default_download_dir
from src.utils.opener import open_path
from src.core.media_processor import MediaProcessor
from src.ui.worker import ConversionWorker, ProbeWorker, WorkerTracker
from src.storage.history_manager import HistoryManager
from src.storage.settings_manager import SettingsManager
from src.ui.dialogs import ask_existing_file
from src.utils.files import free_path


class ConverterWidget(QWidget):
    """Interactive media converter panel supporting MP4 -> MP3, video transcoding, and audio extraction."""

    SUPPORTED_EXTENSIONS = (
        ".mp4", ".mkv", ".avi", ".mov", ".webm", ".flv", ".ts", ".m4v",
        ".mp3", ".wav", ".aac", ".m4a", ".flac", ".ogg", ".wma", ".opus"
    )

    def __init__(
        self,
        history_manager: HistoryManager,
        settings: SettingsManager,
        on_conversion_completed_callback: Optional[Callable[[], None]] = None,
        parent: QWidget | None = None
    ):
        super().__init__(parent)
        self.history_manager = history_manager
        self.settings = settings
        self.on_conversion_completed_callback = on_conversion_completed_callback

        self.default_dir = default_download_dir()

        self.conversion_worker: Optional[ConversionWorker] = None
        self.current_file_info: Optional[dict] = None
        self._probe_token = 0
        self.workers = WorkerTracker(self)
        self._probe_tracker = WorkerTracker(self)

        self._init_ui()
        self._restore_preferences()
        self.setAcceptDrops(True)

    def _init_ui(self) -> None:
        root_layout = QVBoxLayout(self)
        root_layout.setContentsMargins(0, 0, 0, 0)
        root_layout.setSpacing(0)

        scroll_area = QScrollArea()
        scroll_area.setWidgetResizable(True)
        scroll_area.setFrameShape(QFrame.NoFrame)
        scroll_area.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        scroll_area.setStyleSheet("QScrollArea { background: transparent; border: none; }")

        content_widget = QWidget()
        content_widget.setObjectName("converterContentWidget")
        content_widget.setStyleSheet("#converterContentWidget { background: transparent; }")

        main_layout = QVBoxLayout(content_widget)
        main_layout.setContentsMargins(18, 14, 18, 18)
        main_layout.setSpacing(14)

        # 1. Source File Group
        source_group = QGroupBox("1. File Multimediale di Origine")
        source_layout = QVBoxLayout(source_group)
        source_layout.setSpacing(10)
        source_layout.setContentsMargins(12, 16, 12, 12)

        file_row = QHBoxLayout()
        file_row.setSpacing(8)

        self.file_input = QLineEdit()
        self.file_input.setPlaceholderText("Trascina qui un file multimediale oppure clicca 'Sfoglia File'...")
        self.file_input.setFixedHeight(36)
        self.file_input.textChanged.connect(self._on_file_path_changed)
        self.file_input.editingFinished.connect(self._start_probe)
        self.file_input.installEventFilter(self)
        file_row.addWidget(self.file_input)

        self.btn_browse_file = QPushButton("📁 Sfoglia File...")
        self.btn_browse_file.setFixedHeight(36)
        self.btn_browse_file.clicked.connect(self._browse_source_file)
        file_row.addWidget(self.btn_browse_file)

        source_layout.addLayout(file_row)

        # Info card for selected file
        self.info_card = QFrame()
        self.info_card.setStyleSheet(
            "background-color: #242427; border: 1px solid #38383C; border-radius: 6px; padding: 10px 14px;"
        )
        info_layout = QVBoxLayout(self.info_card)
        info_layout.setContentsMargins(8, 8, 8, 8)
        info_layout.setSpacing(6)

        self.info_title_label = QLabel("Nessun file selezionato")
        self.info_title_label.setStyleSheet("font-size: 13px; font-weight: bold; color: #FFFFFF;")
        info_layout.addWidget(self.info_title_label)

        self.info_meta_label = QLabel("Trascina o scegli un file video o audio per visualizzarne i dettagli.")
        self.info_meta_label.setStyleSheet("font-size: 12px; color: #AAAAAA;")
        info_layout.addWidget(self.info_meta_label)

        source_layout.addWidget(self.info_card)
        main_layout.addWidget(source_group)

        # 2. Conversion Options Group
        options_group = QGroupBox("2. Formato e Opzioni di Conversione")
        options_layout = QVBoxLayout(options_group)
        options_layout.setSpacing(12)
        options_layout.setContentsMargins(12, 16, 12, 12)

        # Mode Selection: Audio Extraction vs Video Transcoding
        mode_row = QHBoxLayout()
        mode_row.setSpacing(16)

        self.radio_audio = QRadioButton("🎵 Estrai / Converti in Audio (es. MP4 in MP3, WAV, FLAC...)")
        self.radio_audio.setChecked(True)
        self.radio_audio.toggled.connect(self._on_mode_toggled)
        mode_row.addWidget(self.radio_audio)

        self.radio_video = QRadioButton("🎬 Converti Video (es. in MP4, MKV, WebM, AVI, GIF...)")
        mode_row.addWidget(self.radio_video)

        mode_row.addStretch()
        options_layout.addLayout(mode_row)

        # Target Format Row
        fmt_row = QHBoxLayout()
        fmt_row.setSpacing(10)

        fmt_label = QLabel("Formato di Destinazione:")
        fmt_label.setFixedWidth(160)
        fmt_label.setStyleSheet("font-weight: 500;")
        fmt_row.addWidget(fmt_label)

        self.target_format_combo = QComboBox()
        self.target_format_combo.setFixedHeight(34)
        self.target_format_combo.currentIndexChanged.connect(self._on_format_changed)
        self.target_format_combo.installEventFilter(self)
        fmt_row.addWidget(self.target_format_combo, stretch=2)

        options_layout.addLayout(fmt_row)

        # Audio Bitrate Row
        self.bitrate_row = QHBoxLayout()
        self.bitrate_row.setSpacing(10)

        bitrate_label = QLabel("Qualità / Bitrate Audio:")
        bitrate_label.setFixedWidth(160)
        bitrate_label.setStyleSheet("font-weight: 500;")
        self.bitrate_row.addWidget(bitrate_label)

        self.bitrate_combo = QComboBox()
        self.bitrate_combo.setFixedHeight(34)
        self.bitrate_combo.addItem("128 kbps (File compresso leggero)", userData="128k")
        self.bitrate_combo.addItem("192 kbps (Standard consigliato)", userData="192k")
        self.bitrate_combo.addItem("256 kbps (Alta qualità)", userData="256k")
        self.bitrate_combo.addItem("320 kbps (Massima fedeltà MP3)", userData="320k")
        self.bitrate_combo.setCurrentIndex(1)  # Default: 192k
        self.bitrate_combo.installEventFilter(self)
        self.bitrate_row.addWidget(self.bitrate_combo, stretch=2)

        options_layout.addLayout(self.bitrate_row)

        # Video Quality Row (shown when Video mode is selected)
        self.video_quality_row = QHBoxLayout()
        self.video_quality_row.setSpacing(10)

        vquality_label = QLabel("Compressione Video:")
        vquality_label.setFixedWidth(160)
        vquality_label.setStyleSheet("font-weight: 500;")
        self.video_quality_row.addWidget(vquality_label)

        self.video_quality_combo = QComboBox()
        self.video_quality_combo.setFixedHeight(34)
        self.video_quality_combo.addItem("Qualità Standard (Bilanciata - Consigliata)", userData="medium")
        self.video_quality_combo.addItem("Alta Qualità (Massima fedeltà visiva)", userData="high")
        self.video_quality_combo.addItem("Compressione Rapida (File più piccolo)", userData="low")
        self.video_quality_combo.installEventFilter(self)
        self.video_quality_row.addWidget(self.video_quality_combo, stretch=2)

        options_layout.addLayout(self.video_quality_row)

        main_layout.addWidget(options_group)

        # 3. Output Destination Group
        dest_group = QGroupBox("3. Salvataggio e Cartella di Destinazione")
        dest_layout = QVBoxLayout(dest_group)
        dest_layout.setSpacing(10)
        dest_layout.setContentsMargins(12, 16, 12, 12)

        dest_row = QHBoxLayout()
        dest_row.setSpacing(8)

        self.dest_folder_input = QLineEdit(self.default_dir)
        self.dest_folder_input.setFixedHeight(36)
        self.dest_folder_input.textChanged.connect(self._update_output_preview)
        dest_row.addWidget(self.dest_folder_input)

        self.btn_browse_dest = QPushButton("📂 Sfoglia...")
        self.btn_browse_dest.setFixedHeight(36)
        self.btn_browse_dest.clicked.connect(self._browse_dest_folder)
        dest_row.addWidget(self.btn_browse_dest)

        dest_layout.addLayout(dest_row)

        self.output_preview_label = QLabel("Salvataggio: --")
        self.output_preview_label.setStyleSheet("font-size: 12px; color: #4CAF50; font-weight: 500;")
        dest_layout.addWidget(self.output_preview_label)

        self._populate_target_formats()
        main_layout.addWidget(dest_group)

        # 4. Action and Progress Group
        action_group = QGroupBox("4. Esecuzione Conversione")
        action_layout = QVBoxLayout(action_group)
        action_layout.setSpacing(12)
        action_layout.setContentsMargins(12, 16, 12, 12)

        btn_row = QHBoxLayout()
        btn_row.setSpacing(12)

        self.btn_convert = QPushButton("🔄 Avvia Conversione")
        self.btn_convert.setObjectName("primaryButton")
        self.btn_convert.setEnabled(False)
        self.btn_convert.setFixedHeight(38)
        self.btn_convert.setToolTip("Avvia la conversione (Tasto Invio)")
        self.btn_convert.clicked.connect(self._start_conversion)
        self.btn_convert.installEventFilter(self)
        btn_row.addWidget(self.btn_convert, stretch=2)

        self.btn_cancel = QPushButton("✕ Annulla")
        self.btn_cancel.setObjectName("dangerButton")
        self.btn_cancel.setEnabled(False)
        self.btn_cancel.setFixedHeight(38)
        self.btn_cancel.clicked.connect(self._cancel_conversion)
        btn_row.addWidget(self.btn_cancel, stretch=1)

        action_layout.addLayout(btn_row)

        # Progress bar
        self.progress_bar = QProgressBar()
        self.progress_bar.setRange(0, 100)
        self.progress_bar.setValue(0)
        self.progress_bar.setFixedHeight(22)
        self.progress_bar.setTextVisible(True)
        action_layout.addWidget(self.progress_bar)

        # Status & Stats Frame
        stats_frame = QFrame()
        stats_frame.setStyleSheet(
            "background-color: #262629; border: 1px solid #333336; border-radius: 6px; padding: 6px 12px;"
        )
        stats_layout = QHBoxLayout(stats_frame)
        stats_layout.setContentsMargins(8, 6, 8, 6)

        self.status_label = QLabel("Seleziona un file multimediale per iniziare.")
        self.status_label.setStyleSheet("color: #D4D4D4; font-size: 12px; font-weight: 500;")
        stats_layout.addWidget(self.status_label)

        stats_layout.addStretch()

        self.percent_label = QLabel("Pronto")
        self.percent_label.setStyleSheet("color: #4CAF50; font-weight: bold; font-size: 12px;")
        stats_layout.addWidget(self.percent_label)

        action_layout.addWidget(stats_frame)
        main_layout.addWidget(action_group)

        self.radio_audio.clicked.connect(self._save_mode)
        self.radio_video.clicked.connect(self._save_mode)
        self.target_format_combo.activated.connect(
            lambda _i: self.settings.set(f"converter_format_{self._mode()}", self.target_format_combo.currentData()))
        self.bitrate_combo.activated.connect(lambda _i: self.settings.set("converter_audio_bitrate", self.bitrate_combo.currentData()))
        self.video_quality_combo.activated.connect(lambda _i: self.settings.set("converter_video_quality", self.video_quality_combo.currentData()))
        self.dest_folder_input.editingFinished.connect(self._save_dest_folder)

        main_layout.addStretch()
        scroll_area.setWidget(content_widget)
        root_layout.addWidget(scroll_area)

    def _populate_target_formats(self) -> None:
        self.target_format_combo.clear()
        if self.radio_audio.isChecked():
            self.target_format_combo.addItem("MP3 - Audio Universale (.mp3)", userData="mp3")
            self.target_format_combo.addItem("WAV - Non compresso / Studio (.wav)", userData="wav")
            self.target_format_combo.addItem("AAC - Alta efficienza (.aac)", userData="aac")
            self.target_format_combo.addItem("M4A - Formato Apple (.m4a)", userData="m4a")
            self.target_format_combo.addItem("FLAC - Audio lossless senza perdita (.flac)", userData="flac")
            self.target_format_combo.addItem("OGG - Vorbis Open Source (.ogg)", userData="ogg")
            self.target_format_combo.addItem("Opus - Alta efficienza (.opus)", userData="opus")
            self._set_row_visible(self.bitrate_row, True)
            self._set_row_visible(self.video_quality_row, False)
        else:
            self.target_format_combo.addItem("MP4 - Compatibilità massima H.264/AAC (.mp4)", userData="mp4")
            self.target_format_combo.addItem("MKV - Contenitore Matroska HD (.mkv)", userData="mkv")
            self.target_format_combo.addItem("WebM - Formato Web VP9 (.webm)", userData="webm")
            self.target_format_combo.addItem("AVI - Formato compatibile legacy (.avi)", userData="avi")
            self.target_format_combo.addItem("MOV - Formato Apple QuickTime (.mov)", userData="mov")
            self.target_format_combo.addItem("GIF - Clip animata (.gif)", userData="gif")
            self._set_row_visible(self.bitrate_row, True)
            self._set_row_visible(self.video_quality_row, True)

        saved_format = self.settings.get(f"converter_format_{self._mode()}")
        index = self.target_format_combo.findData(saved_format)
        if index >= 0:
            self.target_format_combo.setCurrentIndex(index)

        self._update_output_preview()

    def _save_dest_folder(self) -> None:
        folder = self.dest_folder_input.text().strip()
        if folder and os.path.isdir(folder):
            self.settings.set("converter_dir", folder)

    def _mode(self) -> str:
        return "audio" if self.radio_audio.isChecked() else "video"

    def _restore_preferences(self) -> None:
        """Loads the last choices. Only user actions (clicked/activated) save, so restoring never overwrites them."""
        saved_dir = self.settings.get("converter_dir")
        if saved_dir and os.path.isdir(saved_dir):
            self.dest_folder_input.setText(saved_dir)
        if self.settings.get("converter_mode") == "video":
            self.radio_video.setChecked(True)  # repopulates the formats, restoring the saved one
        for key, combo in (("converter_audio_bitrate", self.bitrate_combo), ("converter_video_quality", self.video_quality_combo)):
            index = combo.findData(self.settings.get(key))
            if index >= 0:
                combo.setCurrentIndex(index)

    def _save_mode(self) -> None:
        self.settings.set("converter_mode", self._mode())

    def _set_row_visible(self, layout: QHBoxLayout, visible: bool) -> None:
        for i in range(layout.count()):
            item = layout.itemAt(i)
            widget = item.widget()
            if widget:
                widget.setVisible(visible)

    def _on_mode_toggled(self) -> None:
        self._populate_target_formats()

    def _on_format_changed(self) -> None:
        target_fmt = self.target_format_combo.currentData()
        # Hide bitrate if WAV or FLAC (lossless) or GIF
        if target_fmt in ("wav", "flac", "gif"):
            self._set_row_visible(self.bitrate_row, False)
        else:
            self._set_row_visible(self.bitrate_row, True)

        if target_fmt == "gif":
            self._set_row_visible(self.video_quality_row, False)
        elif self.radio_video.isChecked():
            self._set_row_visible(self.video_quality_row, True)

        self._update_output_preview()

    def load_file(self, file_path: str) -> None:
        """Loads a file path into the converter and analyzes its metadata."""
        if file_path and os.path.exists(file_path):
            self.file_input.setText(os.path.abspath(file_path))
            self._start_probe()

    def _browse_source_file(self) -> None:
        filters = (
            "Tutti i file multimediali (*.mp4 *.mkv *.avi *.mov *.webm *.flv *.ts *.m4v *.mp3 *.wav *.aac *.m4a *.flac *.ogg *.wma *.opus);;"
            "Video (*.mp4 *.mkv *.avi *.mov *.webm *.flv *.ts *.m4v);;"
            "Audio (*.mp3 *.wav *.aac *.m4a *.flac *.ogg *.wma *.opus);;"
            "Tutti i file (*.*)"
        )
        file_path, _ = QFileDialog.getOpenFileName(
            self,
            "Seleziona il file da convertire",
            self.default_dir,
            filters
        )
        if file_path:
            self.load_file(file_path)

    def _browse_dest_folder(self) -> None:
        chosen = QFileDialog.getExistingDirectory(
            self,
            "Seleziona cartella di salvataggio",
            self.dest_folder_input.text() or self.default_dir
        )
        if chosen:
            self.dest_folder_input.setText(chosen)
            self._save_dest_folder()

    def is_busy(self) -> bool:
        """True while a conversion is running."""
        return self.workers.busy()

    def shutdown(self, timeout_ms: int = 10000) -> bool:
        """Cancels the running conversion and waits for every thread (called when the window closes)."""
        if self.conversion_worker and self.conversion_worker.isRunning():
            self.conversion_worker.cancel()
        ended = self._probe_tracker.shutdown(timeout_ms)
        return self.workers.shutdown(timeout_ms) and ended

    @staticmethod
    def _clean_path(text: str) -> str:
        return text.strip().strip('"').strip("'")

    def _on_file_path_changed(self, text: str) -> None:
        """Cheap reset while typing; the file is only read (in a worker) when the path is final."""
        self._probe_token += 1  # any probe still running is now stale
        self._reset_selected_file()

    def _apply_mode_availability(self) -> None:
        """Enables only the modes the selected file can actually use (no audio track -> no audio extraction)."""
        info = self.current_file_info
        has_audio = info is None or info.get("has_audio") or not (info.get("has_audio") or info.get("has_video"))
        has_video = info is None or info.get("has_video") or not (info.get("has_audio") or info.get("has_video"))
        self.radio_audio.setEnabled(bool(has_audio))
        self.radio_video.setEnabled(bool(has_video))
        if self.radio_audio.isChecked() and not has_audio:
            self.radio_video.setChecked(True)
        elif self.radio_video.isChecked() and not has_video:
            self.radio_audio.setChecked(True)

    def _reset_selected_file(self) -> None:
        self.current_file_info = None
        self._apply_mode_availability()
        self.info_title_label.setText("Nessun file valido selezionato")
        self.info_meta_label.setText("Trascina o scegli un file video o audio valido.")
        self.btn_convert.setEnabled(False)
        self.output_preview_label.setText("Salvataggio: --")
        self.status_label.setText("Seleziona un file multimediale per iniziare.")

    def _start_probe(self) -> None:
        clean = self._clean_path(self.file_input.text())
        if not (clean and os.path.isfile(clean)):
            return
        self._probe_token += 1
        self.status_label.setText("Lettura del file in corso...")
        worker = ProbeWorker(clean, self._probe_token)
        worker.succeeded.connect(self._on_probe_done)
        self._probe_tracker.start(worker)

    def _on_probe_done(self, path: str, token: int, info: dict) -> None:
        if token != self._probe_token or self._clean_path(self.file_input.text()) != path:
            return  # the user picked another file meanwhile
        self.current_file_info = info
        self.info_title_label.setText(f"📄 {info['file_name']}")
        self.info_meta_label.setText(
            f"Dimensione: {info['file_size_formatted']}  |  "
            f"Durata: {info['duration_formatted']}  |  "
            f"Tipo: {info['summary']}"
        )
        self.btn_convert.setEnabled(True)
        self.status_label.setText("File pronto per la conversione. Premi Invio per avviare!")
        self._apply_mode_availability()
        self._update_output_preview()

    def wait_for_probe(self, timeout_ms: int = 10000) -> bool:
        """Blocks (processing events) until the file read finishes; meant for tests and scripted use."""
        from PySide6.QtCore import QEventLoop, QTimer
        if not self._probe_tracker.count():
            return True
        loop = QEventLoop()
        poll = QTimer()
        poll.setInterval(20)
        poll.timeout.connect(lambda: None if self._probe_tracker.count() else loop.quit())
        deadline = QTimer()
        deadline.setSingleShot(True)
        deadline.setInterval(timeout_ms)
        deadline.timeout.connect(loop.quit)
        poll.start()
        deadline.start()
        loop.exec()
        poll.stop()
        deadline.stop()  # never leave a timer that could fire into a destroyed loop
        return not self._probe_tracker.count()

    def _get_output_filepath(self) -> str:
        if not self.current_file_info:
            return ""
        dest_dir = self.dest_folder_input.text().strip() or self.default_dir
        base_name, _ = os.path.splitext(self.current_file_info["file_name"])
        target_ext = self.target_format_combo.currentData() or "mp3"
        return os.path.join(dest_dir, f"{base_name}.{target_ext}")

    def _update_output_preview(self) -> None:
        out_path = self._get_output_filepath()
        if out_path:
            self.output_preview_label.setText(f"Salvataggio come: {out_path}")
        else:
            self.output_preview_label.setText("Salvataggio: --")

    def _start_conversion(self) -> None:
        if not self.current_file_info or not self.btn_convert.isEnabled():
            return
        if self.conversion_worker and self.conversion_worker.isRunning():
            return

        input_path = self.current_file_info["file_path"]
        target_fmt = self.target_format_combo.currentData() or "mp3"
        output_path = self._get_output_filepath()
        audio_bitrate = self.bitrate_combo.currentData() or "192k"
        video_quality = self.video_quality_combo.currentData() or "medium"

        # Check if output is same as input
        if os.path.abspath(input_path).lower() == os.path.abspath(output_path).lower():
            base, ext = os.path.splitext(output_path)
            output_path = f"{base}_converted{ext}"

        overwrite = False
        if os.path.exists(output_path):
            choice = self._ask_existing_output(output_path)
            if choice == "cancel":
                return
            if choice == "rename":
                output_path = free_path(output_path)
            else:
                overwrite = True

        self.btn_convert.setEnabled(False)
        self.btn_cancel.setEnabled(True)
        self.btn_browse_file.setEnabled(False)
        self.file_input.setEnabled(False)
        self.target_format_combo.setEnabled(False)
        self.bitrate_combo.setEnabled(False)
        self.video_quality_combo.setEnabled(False)
        self.radio_audio.setEnabled(False)
        self.radio_video.setEnabled(False)
        self.btn_browse_dest.setEnabled(False)
        self.dest_folder_input.setEnabled(False)

        self.progress_bar.setValue(0)
        self.status_label.setText("Avvio della conversione...")
        self.percent_label.setText("Inizio...")

        self.conversion_worker = ConversionWorker(
            input_path=input_path,
            output_path=output_path,
            target_format=target_fmt,
            audio_bitrate=audio_bitrate,
            video_quality=video_quality,
            overwrite=overwrite
        )
        self.conversion_worker.progress.connect(self._on_conversion_progress)
        self.conversion_worker.succeeded.connect(self._on_conversion_finished)
        self.conversion_worker.failed.connect(self._on_conversion_error)
        self.conversion_worker.cancelled.connect(self._on_conversion_cancelled)
        self.workers.start(self.conversion_worker)

    def _ask_existing_output(self, output_path: str) -> str:
        """Asks what to do when the output file exists. Returns 'replace', 'rename' or 'cancel'."""
        return ask_existing_file(self, output_path)

    def _on_conversion_progress(self, percent: float, msg: str) -> None:
        self.progress_bar.setValue(int(percent))
        self.status_label.setText(msg)
        self.percent_label.setText(f"{percent:.1f}%")

    def _on_conversion_finished(self, output_path: str) -> None:
        self._reset_ui_state()
        self.progress_bar.setValue(100)
        self.status_label.setText("Conversione completata con successo!")
        self.percent_label.setText("Fatto")

        # Record in history if available
        if os.path.exists(output_path):
            file_size = os.path.getsize(output_path)
            file_name = os.path.basename(output_path)
            in_name = self.current_file_info["file_name"] if self.current_file_info else "File"
            in_ext = os.path.splitext(in_name)[1].upper().lstrip(".")
            out_ext = os.path.splitext(output_path)[1].upper().lstrip(".")

            self.history_manager.add_entry(
                title=f"Conversione: {file_name}",
                url="",
                platform="Convertitore",
                format_id=f"{in_ext} ➜ {out_ext}",
                status="completed",
                kind="conversion",
                source_path=self.current_file_info["file_path"] if self.current_file_info else None,
                file_path=output_path,
                file_size=file_size
            )

        if self.on_conversion_completed_callback:
            self.on_conversion_completed_callback()

        msg_box = QMessageBox(self)
        msg_box.setWindowTitle("Conversione Completata")
        msg_box.setIcon(QMessageBox.Information)
        msg_box.setText(
            f"Il file è stato convertito con successo:\n\n{output_path}\n\nVuoi aprire il file adesso?"
        )

        btn_ok = msg_box.addButton("OK", QMessageBox.RejectRole)
        btn_apri = msg_box.addButton("Apri", QMessageBox.ActionRole)
        btn_apri.setObjectName("primaryButton")
        btn_apri.setMinimumWidth(80)
        btn_ok.setMinimumWidth(80)

        msg_box.setDefaultButton(btn_apri)
        msg_box.exec()

        if msg_box.clickedButton() == btn_apri:
            if os.path.exists(output_path):
                open_path(output_path)

    def _on_conversion_error(self, err_msg: str) -> None:
        self._reset_ui_state()
        self.status_label.setText("Errore durante la conversione.")
        self.percent_label.setText("Errore")
        QMessageBox.critical(self, "Errore di Conversione", f"Impossibile completare la conversione:\n\n{err_msg}")

    def _cancel_conversion(self) -> None:
        if self.conversion_worker and self.conversion_worker.isRunning():
            self.status_label.setText("Annullamento della conversione in corso...")
            self.conversion_worker.cancel()

    def _on_conversion_cancelled(self) -> None:
        self._reset_ui_state()
        self.progress_bar.setValue(0)
        self.status_label.setText("Conversione annullata.")
        self.percent_label.setText("Annullato")
        QMessageBox.information(self, "Annullato", "La conversione è stata annullata e i file parziali sono stati rimossi.")

    def _reset_ui_state(self) -> None:
        self.btn_convert.setEnabled(self.current_file_info is not None)
        self.btn_cancel.setEnabled(False)
        self.btn_browse_file.setEnabled(True)
        self.file_input.setEnabled(True)
        self.target_format_combo.setEnabled(True)
        self.bitrate_combo.setEnabled(True)
        self.video_quality_combo.setEnabled(True)
        self._apply_mode_availability()
        self.btn_browse_dest.setEnabled(True)
        self.dest_folder_input.setEnabled(True)

    # Drag and Drop handlers
    def dragEnterEvent(self, event: QDragEnterEvent) -> None:
        if event.mimeData().hasUrls():
            urls = event.mimeData().urls()
            if urls:
                path = urls[0].toLocalFile()
                _, ext = os.path.splitext(path.lower())
                if ext in self.SUPPORTED_EXTENSIONS or os.path.isfile(path):
                    event.acceptProposedAction()
                    return
        event.ignore()

    def dropEvent(self, event: QDropEvent) -> None:
        urls = event.mimeData().urls()
        if urls:
            path = urls[0].toLocalFile()
            if path and os.path.exists(path):
                self.load_file(path)
                event.acceptProposedAction()

    # Enter key handling
    def eventFilter(self, obj, event: QEvent) -> bool:
        if event.type() == QEvent.KeyPress and isinstance(event, QKeyEvent):
            if event.key() in (Qt.Key_Return, Qt.Key_Enter):
                if obj == self.target_format_combo and hasattr(self.target_format_combo, "view") and self.target_format_combo.view().isVisible():
                    return super().eventFilter(obj, event)
                focused = QApplication.focusWidget()
                if focused in (self.btn_cancel, self.btn_browse_file, self.btn_browse_dest):
                    return super().eventFilter(obj, event)
                self._handle_enter_action()
                return True
        return super().eventFilter(obj, event)

    def keyPressEvent(self, event: QKeyEvent) -> None:
        if event.key() in (Qt.Key_Return, Qt.Key_Enter):
            focused = QApplication.focusWidget()
            if focused in (self.btn_cancel, self.btn_browse_file, self.btn_browse_dest):
                super().keyPressEvent(event)
                return
            self._handle_enter_action()
            event.accept()
            return
        super().keyPressEvent(event)

    def _handle_enter_action(self) -> None:
        if self.conversion_worker and self.conversion_worker.isRunning():
            return
        if self.current_file_info and self.btn_convert.isEnabled():
            self._start_conversion()
        else:
            self._browse_source_file()
