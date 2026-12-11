from __future__ import annotations
from dataclasses import dataclass, field
from typing import List, Optional

from src.utils.formatting import format_duration, format_size


@dataclass
class VideoFormat:
    """Represents a specific video or audio format stream."""
    format_id: str
    ext: str
    resolution: str = "N/A"
    height: Optional[int] = None
    width: Optional[int] = None
    filesize: Optional[int] = None
    vcodec: str = "none"
    acodec: str = "none"
    fps: Optional[float] = None
    tbr: Optional[float] = None  # Total bitrate in kbps
    note: str = ""
    is_video: bool = True
    is_audio: bool = False
    is_muxed: bool = False  # Contains both audio and video
    # What the choice means for the downloader:
    # auto_best (best video+audio), audio_extract (best audio converted to MP3),
    # video (video-only stream + separate audio), audio (audio stream as-is), muxed (single file as-is)
    kind: str = "video"

    @property
    def codec_label(self) -> str:
        """Short human name of the video codec (empty when unknown)."""
        vcodec = (self.vcodec or "").lower()
        for prefix, label in (("avc", "H.264"), ("h264", "H.264"), ("vp09", "VP9"), ("vp9", "VP9"),
                              ("av01", "AV1"), ("hev", "H.265"), ("hvc", "H.265")):
            if vcodec.startswith(prefix):
                return label
        return ""

    @property
    def filesize_formatted(self) -> str:
        if not self.filesize or self.filesize <= 0:
            return "~dimensione non nota"
        return format_size(self.filesize)

    @property
    def display_name(self) -> str:
        """User-friendly label for combo box selection."""
        parts = []
        if self.is_audio and not self.is_video:
            parts.append(f"Solo Audio ({self.ext.upper()})")
            if self.tbr:
                parts.append(f"{int(self.tbr)}kbps")
        else:
            if self.resolution and self.resolution != "N/A":
                parts.append(str(self.resolution))
            elif self.height:
                parts.append(f"{self.height}p")
            else:
                parts.append("Video")
            parts.append(f"({self.ext.upper()})")
            if self.codec_label and self.kind in ("video", "muxed"):
                parts.append(f"· {self.codec_label}")
            if self.fps and self.fps > 30:
                parts.append(f"{int(self.fps)}fps")
            if not self.is_muxed and self.acodec == "none":
                parts.append("[Richiede fusione audio]")

        if self.filesize:
            parts.append(f"- {self.filesize_formatted}")
        return " ".join(parts)


@dataclass
class VideoMetadata:
    """Standardized metadata extracted from any supported video platform."""
    id: str
    title: str
    webpage_url: str
    platform: str
    duration_seconds: Optional[int] = None
    uploader: Optional[str] = None
    thumbnail_url: Optional[str] = None
    description: Optional[str] = None
    formats: List[VideoFormat] = field(default_factory=list)

    @property
    def duration_formatted(self) -> str:
        if not self.duration_seconds or self.duration_seconds <= 0:
            return "Durata sconosciuta"
        return format_duration(self.duration_seconds)


@dataclass
class DownloadProgress:
    """Represents real-time download status reported to the UI."""
    status: str = "starting"  # starting, downloading, processing, completed, error, cancelled
    percent: float = 0.0
    speed_bytes_sec: float = 0.0
    eta_seconds: Optional[Union[int, float]] = None
    downloaded_bytes: int = 0
    total_bytes: int = 0
    filename: str = ""
    message: str = ""

    @property
    def speed_formatted(self) -> str:
        if self.speed_bytes_sec <= 0:
            return "-- KB/s"
        return f"{format_size(self.speed_bytes_sec)}/s"

    @property
    def eta_formatted(self) -> str:
        if self.eta_seconds is None:
            return "--:--"
        return format_duration(self.eta_seconds)
