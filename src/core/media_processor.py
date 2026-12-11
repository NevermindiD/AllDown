from __future__ import annotations
import logging
import os
import re
import shutil
import subprocess
import threading
from collections import deque
from typing import Callable, Dict, Any, Optional

from src.core.proc import popen_silent, run_silent
from src.utils.files import remove_file
from src.utils.formatting import format_duration, format_size

logger = logging.getLogger(__name__)

PROBE_TIMEOUT = 5  # seconds: reading a header is instant, a longer wait means a broken file


LOCAL_FFMPEG_NAME = "ffmpeg.exe" if os.name == "nt" else "ffmpeg"  # optional portable copy in <project>/bin

AUDIO_FORMATS = ("mp3", "wav", "aac", "m4a", "flac", "ogg", "opus")
VIDEO_FORMATS = ("mp4", "mkv", "webm", "avi", "mov", "gif")
LOSSLESS_OR_FIXED_AUDIO = ("wav", "flac")  # the bitrate option does not apply

_H264_CRF = {"high": "18", "medium": "23", "low": "28"}
_VP9_CRF = {"high": "28", "medium": "32", "low": "38"}


def build_ffmpeg_args(target_format: str, audio_bitrate: str = "192k", video_quality: str = "medium") -> list:
    """Codec/quality arguments for FFmpeg (everything between the input and the output file). Pure function.

    Every option offered by the UI is used here: audio bitrate for mp3/aac/m4a/ogg/opus and for the audio track
    of every video container; video quality (CRF) for mp4/mkv/mov/webm.
    """
    fmt = target_format.lower().lstrip(".")
    abr = audio_bitrate or "192k"

    if fmt in AUDIO_FORMATS:
        args = ["-vn"]
        if fmt == "wav":
            return args + ["-c:a", "pcm_s16le"]
        if fmt == "flac":
            return args + ["-c:a", "flac"]
        codec = {"mp3": "libmp3lame", "aac": "aac", "m4a": "aac", "ogg": "libvorbis", "opus": "libopus"}[fmt]
        return args + ["-c:a", codec, "-b:a", abr]

    if fmt == "gif":
        return ["-an", "-vf", "fps=12,scale=480:-1:flags=lanczos"]

    if fmt == "webm":
        crf = _VP9_CRF.get(video_quality, "32")
        return ["-c:v", "libvpx-vp9", "-crf", crf, "-b:v", "0", "-c:a", "libopus", "-b:a", abr]
    if fmt == "avi":
        return ["-c:v", "mpeg4", "-q:v", "4", "-c:a", "libmp3lame", "-b:a", abr]

    crf = _H264_CRF.get(video_quality, "23")
    args = ["-c:v", "libx264", "-preset", "fast", "-crf", crf, "-c:a", "aac", "-b:a", abr]
    if fmt == "mp4":
        args += ["-movflags", "+faststart"]
    return args


class MediaProcessorError(Exception):
    """Raised when media processing or FFmpeg execution fails."""
    pass


class ConversionCancelledError(MediaProcessorError):
    """Raised when media conversion is aborted by the user."""
    pass


class MediaProcessor:
    """Manages FFmpeg discovery and media operations like audio/video stream muxing."""

    _cached_ffmpeg_path: Optional[str] = None

    @classmethod
    def get_ffmpeg_path(cls) -> Optional[str]:
        """Locates FFmpeg executable across system PATH, portable bundle or imageio-ffmpeg."""
        if cls._cached_ffmpeg_path and os.path.exists(cls._cached_ffmpeg_path):
            return cls._cached_ffmpeg_path

        # 1. System PATH
        system_ffmpeg = shutil.which("ffmpeg")
        if system_ffmpeg:
            cls._cached_ffmpeg_path = system_ffmpeg
            return system_ffmpeg

        # 2. Local bin folder relative to project root
        local_bin = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(__file__))), "bin", LOCAL_FFMPEG_NAME)
        if os.path.exists(local_bin):
            cls._cached_ffmpeg_path = local_bin
            return local_bin

        # 3. imageio-ffmpeg package
        try:
            import imageio_ffmpeg
            bundled = imageio_ffmpeg.get_ffmpeg_exe()
            if bundled and os.path.exists(bundled):
                cls._cached_ffmpeg_path = bundled
                return bundled
        except ImportError:
            pass

        return None

    @classmethod
    def is_ffmpeg_available(cls) -> bool:
        """Checks if a valid FFmpeg executable is ready to use."""
        return cls.get_ffmpeg_path() is not None

    @classmethod
    def _probe(cls, file_path: str) -> str:
        """Reads only the file header with `ffmpeg -i` (no decoding; exits non-zero by design) and returns its report."""
        ffmpeg_exe = cls.get_ffmpeg_path()
        if not ffmpeg_exe or not os.path.exists(file_path):
            return ""
        try:
            res = run_silent([ffmpeg_exe, "-hide_banner", "-i", os.path.abspath(file_path)], timeout=PROBE_TIMEOUT)
            return res.stderr
        except Exception as ex:
            logger.warning(f"Lettura metadati non riuscita per {file_path}: {ex}")
            return ""

    @staticmethod
    def _parse_duration(report: str) -> Optional[float]:
        match = re.search(r"Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)", report)
        if match:
            h, m, sec = match.groups()
            return int(h) * 3600 + int(m) * 60 + float(sec)
        return None

    @classmethod
    def get_media_duration(cls, file_path: str) -> Optional[float]:
        """Returns the duration in seconds from the file header, or None."""
        return cls._parse_duration(cls._probe(file_path))

    @classmethod
    def get_media_info(cls, file_path: str) -> Dict[str, Any]:
        """Extracts technical metadata about a local video or audio file."""
        if not os.path.exists(file_path):
            return {"file_name": os.path.basename(file_path), "exists": False}

        file_size = os.path.getsize(file_path)
        size_str = format_size(file_size)

        ffmpeg_exe = cls.get_ffmpeg_path()
        duration_sec = None
        has_video = False
        has_audio = False
        video_codec = ""
        audio_codec = ""
        resolution = ""

        report = cls._probe(file_path) if ffmpeg_exe else ""
        if report:
            duration_sec = cls._parse_duration(report)
            has_video = "Video:" in report
            has_audio = "Audio:" in report

            if has_video:
                m_v = re.search(r"Video:\s*([a-zA-Z0-9_-]+)", report)
                if m_v:
                    video_codec = m_v.group(1)
                m_res = re.search(r"Video:.*?(\d{3,5}x\d{3,5})", report)
                if m_res:
                    resolution = m_res.group(1)

            if has_audio:
                m_a = re.search(r"Audio:\s*([a-zA-Z0-9_-]+)", report)
                if m_a:
                    audio_codec = m_a.group(1)

        duration_str = format_duration(duration_sec) if duration_sec else "Durata sconosciuta"

        if has_video and has_audio:
            res_part = f" ({resolution})" if resolution else ""
            summary = f"Video{res_part} + Audio ({audio_codec or 'attivo'})"
        elif has_video:
            res_part = f" ({resolution})" if resolution else ""
            summary = f"Solo Video{res_part}"
        elif has_audio:
            summary = f"Traccia Audio ({audio_codec or 'audio'})"
        else:
            ext = os.path.splitext(file_path)[1].upper().lstrip(".")
            summary = f"File {ext or 'Multimediale'}"

        return {
            "file_path": file_path,
            "file_name": os.path.basename(file_path),
            "file_size": file_size,
            "file_size_formatted": size_str,
            "duration_seconds": duration_sec,
            "duration_formatted": duration_str,
            "has_video": has_video,
            "has_audio": has_audio,
            "video_codec": video_codec,
            "audio_codec": audio_codec,
            "resolution": resolution,
            "summary": summary,
            "exists": True
        }

    @classmethod
    def convert_media(
        cls,
        input_path: str,
        output_path: str,
        target_format: str,
        audio_bitrate: str = "192k",
        video_quality: str = "medium",
        progress_callback: Optional[Callable[[float, str], None]] = None,
        cancel_check: Optional[Callable[[], bool]] = None,
        overwrite: bool = False
    ) -> str:
        """Converts an input media file into the target format with progress reporting and cancellation.

        An existing output file is never replaced unless overwrite=True.
        """
        ffmpeg_exe = cls.get_ffmpeg_path()
        if not ffmpeg_exe:
            raise MediaProcessorError("FFmpeg non è installato o non è stato trovato nel sistema.")

        if not os.path.exists(input_path):
            raise MediaProcessorError(f"File di origine non trovato: {input_path}")

        if not overwrite and os.path.exists(output_path):
            # ffmpeg -n exits 0 on an existing file, which would look like success: refuse explicitly
            raise MediaProcessorError(f"Il file di destinazione esiste già: {output_path}")

        os.makedirs(os.path.dirname(os.path.abspath(output_path)), exist_ok=True)

        target_fmt = target_format.lower().lstrip(".")
        total_duration = cls.get_media_duration(input_path) or 0.0

        cmd = [ffmpeg_exe, "-y" if overwrite else "-n", "-hide_banner", "-nostats", "-loglevel", "error", "-i", os.path.abspath(input_path)]

        cmd.extend(build_ffmpeg_args(target_fmt, audio_bitrate, video_quality))

        cmd.extend(["-progress", "pipe:1", os.path.abspath(output_path)])

        proc = popen_silent(
            cmd,
        )

        # Drain stderr concurrently: an unread pipe fills up (~64 KB) and freezes FFmpeg
        stderr_tail: deque = deque(maxlen=40)

        def drain_stderr() -> None:
            if proc.stderr:
                for err_line in proc.stderr:
                    stderr_tail.append(err_line.rstrip())

        stderr_thread = threading.Thread(target=drain_stderr, daemon=True)
        stderr_thread.start()

        try:
            if progress_callback:
                progress_callback(0.0, "Avvio della conversione...")

            for line in proc.stdout:
                if cancel_check and cancel_check():
                    proc.terminate()
                    try:
                        proc.wait(timeout=2)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()  # on Windows the output stays locked until the process is really gone
                    raise ConversionCancelledError("Conversione annullata dall'utente.")

                line = line.strip()
                if line.startswith("out_time_us="):
                    try:
                        out_us = int(line.split("=")[1])
                        current_sec = out_us / 1_000_000.0
                        if total_duration > 0:
                            pct = min(99.0, max(0.0, (current_sec / total_duration) * 100.0))
                            if progress_callback:
                                progress_callback(pct, f"Conversione in corso: {pct:.1f}%")
                    except ValueError:
                        pass
                elif line == "progress=end":
                    if progress_callback:
                        progress_callback(100.0, "Finalizzazione del file completata!")

            proc.wait()
            stderr_thread.join(2)
            if proc.returncode != 0:
                stderr_text = "\n".join(stderr_tail)
                if cancel_check and cancel_check():
                    raise ConversionCancelledError("Conversione annullata dall'utente.")
                raise MediaProcessorError(f"Errore durante la conversione FFmpeg: {stderr_text.strip()[-300:]}")

            if not os.path.exists(output_path) or os.path.getsize(output_path) == 0:
                raise MediaProcessorError("Il file generato dalla conversione è vuoto o non è stato creato.")

            if progress_callback:
                progress_callback(100.0, "Conversione completata con successo!")

            return output_path

        except ConversionCancelledError:
            if os.path.exists(output_path):
                remove_file(output_path)
            raise
        except Exception as ex:
            if not isinstance(ex, MediaProcessorError):
                raise MediaProcessorError(f"Errore di esecuzione FFmpeg: {str(ex)}") from ex
            raise
