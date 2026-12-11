"""Shared test setup: Qt offscreen, one QApplication, and no writes to the real history database."""
import os

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

import pytest
from PySide6.QtWidgets import QApplication



@pytest.fixture(scope="session")
def qapp():
    app = QApplication.instance()
    if app is None:
        app = QApplication([])
    return app


@pytest.fixture(autouse=True)
def isolated_data_dir(tmp_path, monkeypatch):
    """All per-user folders (history, logs, downloads, quarantine) live in tmp_path during tests."""
    monkeypatch.setenv("UVD_DATA_DIR", str(tmp_path / "uvd_data"))


@pytest.fixture(autouse=True)
def no_real_dns(monkeypatch):
    """Every host name resolves to a public documentation address: tests never touch the network."""
    from src.core.url_manager import URLManager

    monkeypatch.setattr(URLManager, "_getaddrinfo", staticmethod(lambda host, port: [(2, 1, 6, "", ("93.184.216.34", 0))]))


@pytest.fixture
def history(tmp_path):
    from src.storage.history_manager import HistoryManager

    return HistoryManager(str(tmp_path / "history.db"))


@pytest.fixture
def settings(tmp_path):
    from src.storage.settings_manager import SettingsManager

    return SettingsManager(str(tmp_path / "settings.db"))


@pytest.fixture(autouse=True)
def destroy_widgets_between_tests():
    """Deletes every widget a test created, at a safe point (outside any event loop).

    Widgets install themselves as event filters of their children, and Qt connections keep Python closures alive,
    so leftover widgets are neither freed by the garbage collector nor safe to free at interpreter exit (the
    process crashed after the last test passed). Deleting them here, then collecting, keeps runs clean.
    """
    yield
    import gc

    from PySide6.QtCore import QCoreApplication, QEvent

    app = QApplication.instance()
    if app is not None:
        for widget in QApplication.topLevelWidgets():
            widget.close()
            widget.deleteLater()
        app.processEvents()
        QCoreApplication.sendPostedEvents(None, QEvent.DeferredDelete)
    gc.collect()
