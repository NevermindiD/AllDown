"""Background worker threads to keep PySide6 GUI responsive during network operations."""
from __future__ import annotations
import logging
from typing import Optional
from PySide6.QtCore import QObject, QThread, Signal

from src.core.video_analyzer import VideoAnalyzer, VideoAnalyzerError
from src.core.download_manager import DownloadManager, DownloadManagerError, DownloadCancelledError
from src.core.media_processor import MediaProcessor, MediaProcessorError, ConversionCancelledError
from src.core.url_manager import URLValidationError
from src.models.video_info import VideoMetadata, DownloadProgress
from src.storage.history_manager import HistoryManager

logger = logging.getLogger(__name__)


class ProbeWorker(QThread):
    """Thread that reads a local media file's header so the UI never waits for FFmpeg."""
    succeeded = Signal(str, int, dict)  # path, request token, info

    def __init__(self, path: str, token: int):
        super().__init__()
        self.path = path
        self.token = token

    def run(self) -> None:
        self.succeeded.emit(self.path, self.token, MediaProcessor.get_media_info(self.path))


class AnalysisWorker(QThread):
    """Thread for running URL validation and metadata extraction."""
    succeeded = Signal(VideoMetadata)
    failed = Signal(str)

    def __init__(self, url: str, browser_cookies: Optional[str] = None, cookiefile: Optional[str] = None):
        super().__init__()
        self.url = url
        self.browser_cookies = browser_cookies
        self.cookiefile = cookiefile
        self._analyzer = VideoAnalyzer()

    def run(self) -> None:
        try:
            metadata = self._analyzer.analyze(self.url, browser_cookies=self.browser_cookies, cookiefile=self.cookiefile)
            self.succeeded.emit(metadata)
        except (URLValidationError, VideoAnalyzerError) as ex:
            self.failed.emit(str(ex))
        except Exception as ex:
            self.failed.emit(f"Errore imprevisto durante l'analisi: {str(ex)}")


class DownloadWorker(QThread):
    """Thread for running media download, stream muxing and progress dispatching."""
    progress = Signal(DownloadProgress)
    succeeded = Signal(str)  # Returns path of downloaded file
    failed = Signal(str)
    cancelled = Signal()

    def __init__(
        self,
        url: str,
        format_id: str,
        kind: str,
        title: str,
        platform: str,
        output_dir: str,
        history_manager: HistoryManager,
        browser_cookies: Optional[str] = None,
        cookiefile: Optional[str] = None,
        expected_bytes: Optional[int] = None,
        overwrite: bool = False,
        name_suffix: str = ""
    ):
        super().__init__()
        self.url = url
        self.expected_bytes = expected_bytes
        self.overwrite = overwrite
        self.name_suffix = name_suffix
        self.format_id = format_id
        self.kind = kind
        self.title = title
        self.platform = platform
        self.output_dir = output_dir
        self.browser_cookies = browser_cookies
        self.cookiefile = cookiefile
        self._download_manager = DownloadManager(history_manager=history_manager, output_directory=output_dir)

    def cancel(self) -> None:
        self._download_manager.cancel()

    def run(self) -> None:
        def on_progress(p: DownloadProgress):
            self.progress.emit(p)

        try:
            file_path = self._download_manager.download(
                url=self.url,
                format_id=self.format_id,
                kind=self.kind,
                title=self.title,
                platform=self.platform,
                output_dir=self.output_dir,
                browser_cookies=self.browser_cookies,
                cookiefile=self.cookiefile,
                expected_bytes=self.expected_bytes,
                overwrite=self.overwrite,
                name_suffix=self.name_suffix,
                progress_callback=on_progress
            )
            self.succeeded.emit(file_path)
        except DownloadCancelledError:
            self.cancelled.emit()
        except (DownloadManagerError, Exception) as ex:
            self.failed.emit(str(ex))


class ConversionWorker(QThread):
    """Thread for running media file conversion asynchronously using FFmpeg."""
    progress = Signal(float, str)  # percent (0-100), message
    succeeded = Signal(str)         # output_file_path
    failed = Signal(str)
    cancelled = Signal()

    def __init__(
        self,
        input_path: str,
        output_path: str,
        target_format: str,
        audio_bitrate: str = "192k",
        video_quality: str = "medium",
        overwrite: bool = False
    ):
        super().__init__()
        self.overwrite = overwrite
        self.input_path = input_path
        self.output_path = output_path
        self.target_format = target_format
        self.audio_bitrate = audio_bitrate
        self.video_quality = video_quality
        self._is_cancelled = False

    def cancel(self) -> None:
        self._is_cancelled = True

    def run(self) -> None:
        def on_prog(pct: float, msg: str):
            self.progress.emit(pct, msg)

        def check_cancel() -> bool:
            return self._is_cancelled

        try:
            out_file = MediaProcessor.convert_media(
                input_path=self.input_path,
                output_path=self.output_path,
                target_format=self.target_format,
                audio_bitrate=self.audio_bitrate,
                video_quality=self.video_quality,
                progress_callback=on_prog,
                cancel_check=check_cancel,
                overwrite=self.overwrite
            )
            if self._is_cancelled:
                self.cancelled.emit()
            else:
                self.succeeded.emit(out_file)
        except ConversionCancelledError:
            self.cancelled.emit()
        except (MediaProcessorError, Exception) as ex:
            self.failed.emit(str(ex))



class UpdateWorker(QThread):
    """Runs the yt-dlp update (pip) off the UI thread."""
    succeeded = Signal(object)  # UpdateResult
    failed = Signal(str)

    def run(self) -> None:
        from src.core.updater import update_ytdlp

        result = update_ytdlp()
        if result.ok:
            self.succeeded.emit(result)
        else:
            self.failed.emit(result.message)


class WorkerTracker(QObject):
    """Keeps QThread workers alive until their thread has really ended, then drops them (always in the UI thread).

    Freeing a QThread that is still finishing crashes Qt, and a lambda connected to QThread.finished would run in
    the worker's own thread; connecting a bound method of this QObject makes Qt queue the call to the UI thread.
    """

    def __init__(self, parent: QObject | None = None):
        super().__init__(parent)
        self._workers: list = []

    def start(self, worker: QThread) -> None:
        self._workers.append(worker)
        worker.finished.connect(self._reap)  # native QThread.finished (the custom signals no longer shadow it)
        worker.start()

    def _reap(self) -> None:
        worker = self.sender()
        if worker in self._workers:
            worker.wait()  # the thread is already leaving run(): returns at once
            self._workers.remove(worker)

    def count(self) -> int:
        return len(self._workers)

    def busy(self) -> bool:
        return any(w.isRunning() for w in self._workers)

    def wait_all(self, timeout_ms: int = 10000) -> bool:
        """Waits for every tracked thread to end. Returns True if all ended in time."""
        return all(w.wait(timeout_ms) for w in list(self._workers))

    def shutdown(self, timeout_ms: int = 10000) -> bool:
        """Waits for the threads; any that is still running afterwards is terminated (last resort before exit).

        Returns True if every thread ended on its own.
        """
        if self.wait_all(timeout_ms):
            return True
        for w in list(self._workers):
            if w.isRunning():
                logger.warning(f"Thread {type(w).__name__} ancora attivo alla chiusura: terminato")
                try:
                    w.finished.disconnect(self._reap)
                except (RuntimeError, TypeError):
                    pass
                w.terminate()
                w.wait(2000)
        return False
