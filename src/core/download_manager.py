"""Download manager for orchestrating yt-dlp downloads, progress hooks and cancellation."""
from __future__ import annotations
import glob
import os
import shutil
import logging
import time
from typing import Callable, Optional
import yt_dlp
from yt_dlp.utils import DownloadCancelled

from src.config import default_download_dir
from src.core.js_runtime import ydl_js_options
from src.core.media_processor import MediaProcessor
from src.core.security_guard import SecurityGuard, SecurityAlertError
from src.core.errors import is_network_error, translate_error
from src.core.ytdlp_logging import YtdlpLogger
from src.models.video_info import DownloadProgress
from src.storage.history_manager import HistoryManager
from src.utils.files import remove_file, title_budget
from src.utils.formatting import format_size

logger = logging.getLogger(__name__)

MIN_PROGRESS_INTERVAL = 0.1  # seconds between progress updates sent to the UI



class DownloadCancelledError(DownloadCancelled):
    """Raised when the user cancels an in-progress download (a yt-dlp DownloadCancelled, so it is never swallowed)."""
    pass


class DownloadManagerError(Exception):
    """Raised on download execution failure."""
    pass


class DownloadManager:
    """Manages the lifecycle of video downloads, progress reporting, cancellation and cleanup."""

    def __init__(
        self,
        history_manager: HistoryManager,
        output_directory: Optional[str] = None
    ):
        if output_directory is None:
            self.output_directory = default_download_dir()
        else:
            self.output_directory = output_directory

        os.makedirs(self.output_directory, exist_ok=True)
        self.history_manager = history_manager
        self._cancel_requested = False
        self._seen_files: set = set()  # every file name reported by yt-dlp hooks
        self._streams: list = []       # stream file names in order of appearance
        self._last_emit = 0.0
        self._dest_dir: Optional[str] = None

    def cancel(self) -> None:
        """Requests cancellation of current active download."""
        self._cancel_requested = True

    def _check_disk_space(self, target_dir: str, min_mb: int = 100, expected_bytes: Optional[int] = None) -> None:
        """Verifies sufficient free disk space exists before initiating download.

        The requirement is max(min_mb, 1.2 x the estimated size of the chosen format) when the size is known.
        """
        if expected_bytes and expected_bytes > 0:
            min_mb = max(min_mb, int(expected_bytes * 1.2 / (1024 * 1024)) + 1)
        try:
            usage = shutil.disk_usage(target_dir)
            free_mb = usage.free / (1024 * 1024)
            if free_mb < min_mb:
                raise DownloadManagerError(
                    f"Spazio su disco insufficiente ({free_mb:.1f} MB liberi). Sono necessari almeno {min_mb} MB."
                )
        except OSError as ex:
            logger.warning(f"Impossibile verificare lo spazio su disco: {ex}")

    def download(
        self,
        url: str,
        format_id: str = "bv*+ba/b",
        kind: str = "video",
        title: str = "Video",
        platform: str = "Web",
        output_dir: Optional[str] = None,
        browser_cookies: Optional[str] = None,
        cookiefile: Optional[str] = None,
        expected_bytes: Optional[int] = None,
        overwrite: bool = False,
        name_suffix: str = "",
        progress_callback: Optional[Callable[[DownloadProgress], None]] = None
    ) -> str:
        """Downloads a video stream or extracts audio, updating progress along the way.

        An existing file is kept (the download is skipped) unless overwrite=True; name_suffix (e.g. ' (1)') is
        appended to the file name to keep both copies.

        A cancel() issued before this call (the flag starts False on a new manager) is honoured immediately.
        """
        if self._cancel_requested:
            raise DownloadCancelledError("Download annullato dall'utente.")
        self._seen_files = set()
        self._streams = []
        self._last_emit = 0.0
        self._dest_dir = None

        dest_dir = output_dir or self.output_directory
        os.makedirs(dest_dir, exist_ok=True)
        self._dest_dir = dest_dir
        self._check_disk_space(dest_dir, expected_bytes=expected_bytes)

        # Record in history as in-progress
        history_id = self.history_manager.add_entry(
            title=title,
            url=url,
            platform=platform,
            format_id=format_id,
            status="in_progress"
        )

        ffmpeg_path = MediaProcessor.get_ffmpeg_path()
        outtmpl = os.path.join(dest_dir, f"%(title).{title_budget(dest_dir)}B [%(id)s]{name_suffix}.%(ext)s")

        # Only the explicit "audio_extract" choice converts to MP3; video-only formats never do
        is_audio_only = kind == "audio_extract"

        ydl_opts = {
            "format": format_id,
            "outtmpl": outtmpl,
            "logger": YtdlpLogger(),
            "noprogress": True,
            "noplaylist": True,
            "retries": 5,
            "fragment_retries": 5,
            "windowsfilenames": True,
            # Merge into mp4 container by default for max compatibility
            "merge_output_format": "mp4",
            "overwrites": bool(overwrite),
        }

        if kind in ("auto_best", "video"):
            # Prefer H.264/AAC among equally sized streams so the merged mp4 plays everywhere
            ydl_opts["format_sort"] = ["res", "vcodec:h264", "acodec:aac"]

        ydl_opts.update(ydl_js_options())

        if cookiefile and os.path.isfile(cookiefile):
            ydl_opts["cookiefile"] = cookiefile
        elif browser_cookies:
            ydl_opts["cookiesfrombrowser"] = (browser_cookies.lower(),)

        if ffmpeg_path:
            ydl_opts["ffmpeg_location"] = ffmpeg_path
            if is_audio_only:
                ydl_opts["postprocessors"] = [{
                    "key": "FFmpegExtractAudio",
                    "preferredcodec": "mp3",
                    "preferredquality": "192",
                }]

        def ytdl_hook(d: dict) -> None:
            if self._cancel_requested:
                raise DownloadCancelledError("Download annullato dall'utente.")

            status = d.get("status")
            filename = d.get("filename", "")
            for name in (filename, d.get("tmpfilename")):
                if name:
                    self._seen_files.add(name)

            if filename and filename not in self._streams:
                self._streams.append(filename)

            if not progress_callback:
                return

            info = d.get("info_dict") or {}
            total_streams = max(1, len(info.get("requested_formats") or []), len(self._streams))
            stream_index = self._streams.index(filename) if filename in self._streams else 0
            is_last_stream = stream_index + 1 >= total_streams

            if status == "downloading":
                now = time.monotonic()
                if now - self._last_emit < MIN_PROGRESS_INTERVAL:
                    return  # keep the UI free from event floods
                self._last_emit = now

                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                downloaded = d.get("downloaded_bytes", 0)
                speed = d.get("speed") or 0.0
                eta_raw = d.get("eta")
                eta = None
                if eta_raw is not None:
                    try:
                        eta_val = int(round(float(eta_raw)))
                        if eta_val >= 0:
                            eta = eta_val
                    except (ValueError, TypeError, OverflowError):
                        eta = None

                if total > 0:
                    stream_fraction = min(downloaded / total, 1.0)
                    percent = (stream_index + stream_fraction) / total_streams * 100.0
                else:
                    percent = -1.0  # unknown total: the UI shows an indeterminate bar

                label = ""
                if total_streams > 1:
                    kind_name = "Audio" if info.get("vcodec") in (None, "none") and info.get("acodec") not in (None, "none") else "Video"
                    label = f"{kind_name} {stream_index + 1}/{total_streams}: "
                text = f"{label}{max(percent, 0.0):.1f}%" if percent >= 0 else f"{label}{format_size(downloaded)} scaricati"

                progress_callback(DownloadProgress(
                    status="downloading",
                    percent=percent,
                    speed_bytes_sec=speed,
                    eta_seconds=eta,
                    downloaded_bytes=downloaded,
                    total_bytes=total,
                    filename=os.path.basename(filename),
                    message=f"Download in corso: {text}"
                ))

            elif status == "finished" and is_last_stream:
                progress_callback(DownloadProgress(
                    status="processing",
                    percent=100.0,
                    filename=os.path.basename(filename),
                    message="Finalizzazione file e unione flussi..."
                ))

        def postprocessor_hook(d: dict) -> None:
            # Cannot interrupt a running FFmpeg, but stops before the next post-processor starts
            if self._cancel_requested and d.get("status") == "started":
                raise DownloadCancelledError("Download annullato dall'utente.")

        ydl_opts["progress_hooks"] = [ytdl_hook]
        ydl_opts["postprocessor_hooks"] = [postprocessor_hook]

        final_filepath = ""
        try:
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info = ydl.extract_info(url, download=True)
                final_filepath = self._resolve_final_path(ydl, info)

            if not final_filepath or not os.path.exists(final_filepath):
                raise DownloadManagerError("Il file scaricato non è stato trovato sul disco.")

            # Deep binary inspection and malware/spoofing prevention
            SecurityGuard.verify_downloaded_file(final_filepath)

            file_size = os.path.getsize(final_filepath)
            self.history_manager.update_entry(
                entry_id=history_id,
                status="completed",
                file_path=final_filepath,
                file_size=file_size
            )

            if progress_callback:
                progress_callback(DownloadProgress(
                    status="completed",
                    percent=100.0,
                    filename=os.path.basename(final_filepath),
                    message="Download completato con successo!"
                ))

            return final_filepath

        except DownloadCancelledError:
            self._cleanup_partial_files()
            self.history_manager.update_entry(
                entry_id=history_id,
                status="cancelled",
                error_message="Annullato dall'utente"
            )
            if progress_callback:
                progress_callback(DownloadProgress(
                    status="cancelled",
                    message="Operazione annullata."
                ))
            raise

        except Exception as ex:
            if isinstance(ex, (SecurityAlertError, DownloadManagerError)):
                error_msg = str(ex)
            else:
                error_msg = translate_error(str(ex))
            resumable = is_network_error(str(ex)) and not isinstance(ex, (SecurityAlertError, DownloadManagerError))
            if resumable:
                # Keep .part/.ytdl and finished streams: a retry resumes instead of starting over
                error_msg = f"{error_msg} Il download parziale è stato conservato: riprovando riprende da dove si era fermato."
            else:
                self._cleanup_partial_files()
            self.history_manager.update_entry(
                entry_id=history_id,
                status="blocked" if isinstance(ex, SecurityAlertError) else "failed",
                error_message=error_msg
            )
            if progress_callback:
                progress_callback(DownloadProgress(
                    status="error",
                    message=f"Errore: {error_msg}"
                ))
            raise DownloadManagerError(error_msg) from ex

    @staticmethod
    def _resolve_final_path(ydl, info: dict) -> str:
        """Path of the file after all post-processing (merge, audio extraction), as reported by yt-dlp."""
        for item in reversed((info or {}).get("requested_downloads") or []):
            path = item.get("filepath")
            if path:
                return path
        return ydl.prepare_filename(info)

    def _cleanup_partial_files(self) -> None:
        """Removes every file this download created (streams, .part, .ytdl, .part-Frag*), only inside the destination."""
        if not self._dest_dir:
            return
        root = os.path.realpath(self._dest_dir)
        for name in self._seen_files:
            base = os.path.realpath(name)
            if os.path.dirname(base) != root:
                continue
            candidates = {base, f"{base}.part", f"{base}.ytdl"}
            candidates.update(glob.glob(glob.escape(base) + ".part*"))
            for path in candidates:
                if os.path.isfile(path):
                    remove_file(path)
