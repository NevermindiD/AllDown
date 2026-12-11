import logging
import os

from src import logging_setup
from src.core.errors import translate_error
from src.storage.history_manager import HistoryManager
from src.utils.redact import redact_text, redact_url

ZOOM = "https://us02web.zoom.us/rec/share/abc?pwd=XyZ123"


def test_redact_url():
    assert redact_url(ZOOM) == "https://us02web.zoom.us/rec/share/abc?pwd=***"
    assert redact_url("https://x.com/v?sig=AAA&expires=99#t=5") == "https://x.com/v?sig=***&expires=99#t=5"
    assert redact_url("https://x.com/v?PWD=s&a=1") == "https://x.com/v?PWD=***&a=1"
    assert redact_url("https://x.com/watch") == "https://x.com/watch"
    assert redact_url("plain text") == "plain text"


def test_redact_text():
    assert redact_text(f"fail on {ZOOM} now") == "fail on https://us02web.zoom.us/rec/share/abc?pwd=*** now"


def test_history_stores_redacted(tmp_path):
    m = HistoryManager(db_path=str(tmp_path / "h.db"))
    m.add_entry("t", ZOOM, "Zoom")
    assert m.get_history()[0]["url"].endswith("pwd=***")


def test_log_redacted(tmp_path):
    path = logging_setup.setup_logging(str(tmp_path / "logs"))
    try:
        logging.getLogger("t").warning("bad %s", ZOOM)
        try:
            raise ValueError(f"boom {ZOOM}")
        except ValueError:
            logging.getLogger("t").exception("x")
        for h in logging.getLogger().handlers:
            h.flush()
        text = open(path, encoding="utf-8").read()
    finally:
        logging_setup.remove_file_handlers()
    assert "pwd=***" in text and "XyZ123" not in text


def test_translate_error_redacted():
    out = translate_error(f"ERROR: weird failure at {ZOOM}")
    assert "pwd=***" in out and "XyZ123" not in out
