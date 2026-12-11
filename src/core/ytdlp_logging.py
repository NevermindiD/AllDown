"""Adapter that routes yt-dlp messages to the standard logging module (instead of discarding them)."""
import logging

_logger = logging.getLogger("yt_dlp")


class YtdlpLogger:
    """Implements the logger interface yt-dlp expects (debug/info/warning/error)."""

    def debug(self, msg: str) -> None:
        # yt-dlp sends its normal output through debug() prefixed with "[debug] " only for verbose lines
        _logger.debug(msg)

    def info(self, msg: str) -> None:
        _logger.info(msg)

    def warning(self, msg: str) -> None:
        _logger.warning(msg)

    def error(self, msg: str) -> None:
        _logger.error(msg)
