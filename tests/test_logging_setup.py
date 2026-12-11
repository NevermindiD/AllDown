import logging
import os
import sys
import threading

import pytest

from src import logging_setup


@pytest.fixture
def log_file(tmp_path):
    path = logging_setup.setup_logging(str(tmp_path / "logs"))
    yield path
    logging_setup.remove_file_handlers()


def flush():
    for h in logging.getLogger().handlers:
        h.flush()


def test_setup_creates_log_and_is_idempotent(log_file, tmp_path):
    again = logging_setup.setup_logging(str(tmp_path / "logs"))
    assert again == log_file
    file_handlers = [h for h in logging.getLogger().handlers if hasattr(h, logging_setup._HANDLER_TAG)]
    assert len(file_handlers) == 1
    logging.getLogger("t").warning("ciao dal test")
    flush()
    assert "ciao dal test" in open(log_file, encoding="utf-8").read()


def test_cookies_never_reach_the_log(log_file):
    logging.getLogger("t").warning("Cookie: SID=secret123; other=abc")
    logging.getLogger("t").info("cookiefile=/home/me/cookies.txt")
    flush()
    text = open(log_file, encoding="utf-8").read()
    assert "secret123" not in text and "/home/me/cookies.txt" not in text
    assert "[nascosto]" in text


def test_unhandled_exceptions_are_logged_and_reported(qapp, log_file, monkeypatch):
    old_hook, old_thread_hook = sys.excepthook, threading.excepthook
    shown = []
    try:
        bridge = logging_setup.install_excepthooks(log_file)
        bridge.raised.disconnect()
        bridge.raised.connect(shown.append)
        try:
            raise ValueError("boom di prova")
        except ValueError:
            sys.excepthook(*sys.exc_info())

        def worker():
            raise RuntimeError("boom nel thread")

        t = threading.Thread(target=worker)
        t.start()
        t.join()
        flush()
    finally:
        sys.excepthook, threading.excepthook = old_hook, old_thread_hook
    text = open(log_file, encoding="utf-8").read()
    assert "boom di prova" in text and "Traceback" in text
    assert "boom nel thread" in text
    assert any("boom" in s for s in shown)
