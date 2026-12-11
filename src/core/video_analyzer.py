"""Video analyzer that extracts metadata and available formats using yt-dlp and custom extractors."""
from __future__ import annotations
import logging
from typing import Any, Dict, List, Optional
import yt_dlp

from src.core.errors import translate_error
from src.core.url_manager import URLManager, URLValidationError
from src.core.js_runtime import ydl_js_options
from src.core.media_processor import MediaProcessor
from src.core.ytdlp_logging import YtdlpLogger
from src.models.video_info import VideoFormat, VideoMetadata

logger = logging.getLogger(__name__)


class VideoAnalyzerError(Exception):
    """Raised when video analysis fails."""
    pass


class VideoAnalyzer:
    """Extracts platform metadata and available quality formats from video URLs."""

    def __init__(self):
        self._ffmpeg_path = MediaProcessor.get_ffmpeg_path()

    def _get_ydl_options(self, browser_cookies: Optional[str] = None, cookiefile: Optional[str] = None) -> Dict[str, Any]:
        opts: Dict[str, Any] = {
            "extract_flat": False,
            "skip_download": True,
            "logger": YtdlpLogger(),
            "noprogress": True,
            "socket_timeout": 20,
            "noplaylist": True,
        }
        opts.update(ydl_js_options())
        if self._ffmpeg_path:
            opts["ffmpeg_location"] = self._ffmpeg_path
        if cookiefile and os.path.isfile(cookiefile):
            opts["cookiefile"] = cookiefile
        elif browser_cookies:
            opts["cookiesfrombrowser"] = (browser_cookies.lower(),)
        return opts

    def analyze(self, url: str, browser_cookies: Optional[str] = None, cookiefile: Optional[str] = None) -> VideoMetadata:
        """Validates and analyzes a video URL, returning standardized VideoMetadata."""
        valid_url = URLManager.validate_url(url)
        platform_name = URLManager.detect_platform(valid_url)

        ydl_opts = self._get_ydl_options(browser_cookies=browser_cookies, cookiefile=cookiefile)

        try:
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info_dict = ydl.extract_info(valid_url, download=False)

            if not info_dict:
                raise VideoAnalyzerError("Nessuna informazione estratta per l'URL indicato.")

            if info_dict.get("_type") == "playlist" or "entries" in info_dict:
                raise VideoAnalyzerError("È una playlist: incolla il link di un singolo video.")
            if info_dict.get("is_live") or info_dict.get("live_status") in ("is_live", "is_upcoming"):
                raise VideoAnalyzerError("È una diretta (o non ancora iniziata): non può essere scaricata finché è in corso.")

            return self._build_metadata(info_dict, valid_url, platform_name)

        except yt_dlp.utils.DownloadError as ex:
            raise VideoAnalyzerError(translate_error(str(ex))) from ex

        except URLValidationError:
            raise
        except Exception as ex:
            if isinstance(ex, VideoAnalyzerError):
                raise
            raise VideoAnalyzerError(f"Errore inatteso durante l'analisi: {str(ex)}") from ex

    def _build_metadata(self, info: Dict[str, Any], url: str, platform_name: str) -> VideoMetadata:
        title = info.get("title") or "Video senza titolo"
        video_id = str(info.get("id") or "unknown_id")
        duration = info.get("duration")
        if duration is not None:
            duration = int(duration)
        uploader = info.get("uploader") or info.get("channel") or info.get("creator")
        thumbnail = info.get("thumbnail")
        description = info.get("description")

        raw_formats = info.get("formats") or []
        usable_formats = [f for f in raw_formats if not f.get("has_drm")]
        if raw_formats and not usable_formats:
            raise VideoAnalyzerError("Il contenuto è protetto da DRM e non può essere scaricato.")
        raw_formats = usable_formats
        parsed_formats = self._parse_formats(raw_formats)

        return VideoMetadata(
            id=video_id,
            title=title,
            webpage_url=url,
            platform=platform_name if platform_name != "Web / Generico" else (info.get("extractor_key") or platform_name),
            duration_seconds=duration,
            uploader=uploader,
            thumbnail_url=thumbnail,
            description=description,
            formats=parsed_formats,
        )

    def _parse_formats(self, raw_formats: List[Dict[str, Any]], ffmpeg_available: Optional[bool] = None) -> List[VideoFormat]:
        """Filters, deduplicates and organizes video and audio streams.

        Without FFmpeg, choices that need merging or conversion are not offered.
        """
        if ffmpeg_available is None:
            ffmpeg_available = self._ffmpeg_path is not None
        formats: List[VideoFormat] = []

        if ffmpeg_available:
            formats.append(VideoFormat(
                format_id="bv*+ba/b",
                ext="mp4",
                resolution="Migliore Qualità (Automatica)",
                note="Consigliata: seleziona la massima risoluzione video e audio disponibile",
                is_muxed=True,
                is_video=True,
                is_audio=True,
                kind="auto_best",
            ))
            formats.append(VideoFormat(
                format_id="bestaudio/best",
                ext="mp3",
                resolution="Solo Audio (Migliore qualità)",
                note="Estrae solo la traccia audio",
                is_video=False,
                is_audio=True,
                is_muxed=False,
                kind="audio_extract",
            ))
        else:
            formats.append(VideoFormat(
                format_id="b",
                ext="mp4",
                resolution="Migliore Qualità (file unico, senza FFmpeg)",
                note="FFmpeg non trovato: solo formati che non richiedono unione",
                is_muxed=True,
                is_video=True,
                is_audio=True,
                kind="auto_best",
            ))
            formats.append(VideoFormat(
                format_id="bestaudio/best",
                ext="originale",
                resolution="Solo Audio (formato originale)",
                note="FFmpeg non trovato: nessuna conversione in MP3",
                is_video=False,
                is_audio=True,
                is_muxed=False,
                kind="audio",
            ))

        # Filter real streams, keeping the best variant for each (kind, resolution, codec) group
        best_by_key: Dict[tuple, VideoFormat] = {}
        for f in raw_formats:
            vcodec = f.get("vcodec") or "none"
            acodec = f.get("acodec") or "none"

            # Skip storyboard / image slices
            if f.get("format_note") == "storyboard" or (vcodec == "none" and acodec == "none"):
                continue

            height = f.get("height")
            width = f.get("width")
            filesize = f.get("filesize") or f.get("filesize_approx")
            fps = f.get("fps")
            tbr = f.get("tbr")
            ext = f.get("ext") or "mp4"
            fmt_id = str(f.get("format_id"))

            is_video = vcodec != "none"
            is_audio = acodec != "none"
            is_muxed = is_video and is_audio

            if height:
                res = f"{height}p"
            elif width:
                res = f"{width}w"
            elif f.get("resolution"):
                res = str(f.get("resolution"))
            elif is_audio and not is_video:
                res = "Audio"
            else:
                res = "Standard"

            if is_muxed:
                kind = "muxed"
                actual_format_id = fmt_id
            elif is_video:
                if not ffmpeg_available:
                    continue  # video-only streams need FFmpeg to be merged with audio
                kind = "video"
                # Explicit audio pairing: no silent "/best" fallback to a different quality
                actual_format_id = f"{fmt_id}+bestaudio[ext=m4a]/{fmt_id}+bestaudio"
            else:
                kind = "audio"
                actual_format_id = fmt_id

            fmt = VideoFormat(
                format_id=actual_format_id,
                ext=ext,
                resolution=res,
                height=height,
                width=width,
                filesize=filesize,
                vcodec=vcodec,
                acodec=acodec,
                fps=fps,
                tbr=tbr,
                note=f.get("format_note") or "",
                is_video=is_video,
                is_audio=is_audio,
                is_muxed=is_muxed,
                kind=kind,
            )
            if kind == "audio":
                key = (kind, ext)
            else:
                key = (kind, height, bool(fps and fps > 30), fmt.codec_label or vcodec.split(".")[0])

            current = best_by_key.get(key)
            if current is None or (tbr or 0) >= (current.tbr or 0):
                best_by_key[key] = fmt
        formats.extend(best_by_key.values())

        # Sort: Automatic best formats first, then video descending by height, then audio
        def sort_key(fmt: VideoFormat):
            if fmt.kind == "auto_best":
                return (100, 99999, 0)
            if fmt.kind == "audio_extract":
                return (90, 0, 0)
            if fmt.is_video and fmt.height:
                return (50, fmt.height, fmt.tbr or 0)
            if fmt.is_video:
                return (40, 0, fmt.tbr or 0)
            return (10, 0, fmt.tbr or 0)

        formats.sort(key=sort_key, reverse=True)
        return formats
