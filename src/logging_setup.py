"""File logging and last-resort handlers for unexpected exceptions (also in worker threads)."""
from __future__ import annotations
import logging
import os
import re
import sys
import threading
from logging.handlers import RotatingFileHandler
from typing import Optional

from PySide6.QtCore import QObject, Signal
from PySide6.QtWidgets import QApplication, QMessageBox

from src.config import log_dir
from src.utils.redact import redact_text

LOG_FILE_NAME = "app.log"
_HANDLER_TAG = "_uvd_file_handler"

_COOKIE_VALUE = re.compile(r"(?i)(set-cookie|cookie|cookies|cookiefile|cookiesfrombrowser)(\s*[:=]\s*)(\S.*)")


class RedactFilter(logging.Filter):
    """Hides anything that follows a cookie marker: cookies and cookie file paths must never reach the log."""

    def filter(self, record: logging.LogRecord) -> bool:
        message = record.getMessage()
        if _COOKIE_VALUE.search(message):
            record.msg = _COOKIE_VALUE.sub(r"\1\2[nascosto]", message)
            record.args = ()
            message = record.msg
        safe = redact_text(message)
        if safe != message:
            record.msg = safe
            record.args = ()
        if record.exc_info:  # exception text is formatted later: pre-render it redacted
            record.exc_text = redact_text(logging.Formatter().formatException(record.exc_info))
        return True


def setup_logging(directory: Optional[str] = None, level: int = logging.INFO) -> str:
    """Logs to <log dir>/app.log (1 MB x 3 files). Safe to call more than once. Returns the log file path."""
    directory = directory or log_dir()
    os.makedirs(directory, exist_ok=True)
    path = os.path.join(directory, LOG_FILE_NAME)
    root = logging.getLogger()
    for h in root.handlers:
        if getattr(h, _HANDLER_TAG, None) == path:
            return path
    handler = RotatingFileHandler(path, maxBytes=1_000_000, backupCount=3, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s: %(message)s"))
    handler.addFilter(RedactFilter())
    setattr(handler, _HANDLER_TAG, path)
    root.addHandler(handler)
    root.setLevel(level)
    return path


def remove_file_handlers() -> None:
    root = logging.getLogger()
    for h in list(root.handlers):
        if hasattr(h, _HANDLER_TAG):
            root.removeHandler(h)
            h.close()


class _ErrorBridge(QObject):
    """Lets any thread request the error dialog; Qt queues the call onto the UI thread."""
    raised = Signal(str)


def install_excepthooks(log_path: str) -> _ErrorBridge:
    """Logs unhandled exceptions (main thread and worker threads) and tells the user where the log is."""
    bridge = _ErrorBridge()

    def show(text: str) -> None:
        if QApplication.instance() is not None:
            QMessageBox.critical(None, "Errore imprevisto", f"{text}\n\nDettagli nel file di log:\n{log_path}")

    bridge.raised.connect(show)
    log = logging.getLogger("uvd.unhandled")

    def handle(exc_type, exc, tb) -> None:
        if issubclass(exc_type, KeyboardInterrupt):
            sys.__excepthook__(exc_type, exc, tb)
            return
        log.error("Eccezione non gestita", exc_info=(exc_type, exc, tb))
        bridge.raised.emit(f"{exc_type.__name__}: {exc}")

    sys.excepthook = handle
    threading.excepthook = lambda args: handle(args.exc_type, args.exc_value, args.exc_traceback)
    return bridge
