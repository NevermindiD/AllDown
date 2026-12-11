import subprocess
import sys

import pytest
from PySide6.QtWidgets import QMessageBox

from src.core import updater
from src.core.updater import UpdateResult, update_ytdlp
from tests.helpers import wait_until


class Runner:
    """Fake for run_silent: answers the version probe and the pip call from a script."""

    def __init__(self, versions, pip_rc=0, pip_err=""):
        self.versions = list(versions)
        self.pip_rc, self.pip_err = pip_rc, pip_err
        self.calls = []

    def __call__(self, cmd, timeout=None, **kw):
        self.calls.append(cmd)
        if cmd[1] == "-c":
            return subprocess.CompletedProcess(cmd, 0, stdout=self.versions.pop(0) + "\n", stderr="")
        return subprocess.CompletedProcess(cmd, self.pip_rc, stdout="", stderr=self.pip_err)


def test_update_reports_old_and_new_version():
    r = Runner(["2026.08.19", "2026.10.01"])
    result = update_ytdlp(r)
    assert result.ok and result.changed and (result.old_version, result.new_version) == ("2026.08.19", "2026.10.01")
    pip = [c for c in r.calls if c[1] == "-m"][0]
    assert pip[:5] == [sys.executable, "-m", "pip", "install", "--upgrade"] and pip[-1] == "yt-dlp"


def test_already_up_to_date_is_not_a_change():
    result = update_ytdlp(Runner(["2026.10.01", "2026.10.01"]))
    assert result.ok and not result.changed


def test_pip_failure_is_reported_not_raised():
    result = update_ytdlp(Runner(["2026.08.19"], pip_rc=1, pip_err="ERROR: Could not find a version\nNo matching distribution"))
    assert not result.ok and "No matching distribution" in result.message


def test_exception_while_running_pip_is_reported():
    def boom(cmd, timeout=None, **kw):
        if cmd[1] == "-c":
            return subprocess.CompletedProcess(cmd, 0, stdout="1\n", stderr="")
        raise subprocess.TimeoutExpired(cmd, timeout)

    result = update_ytdlp(boom)
    assert not result.ok and "non riuscito" in result.message


def test_real_installed_version_is_readable():
    installed = updater.installed_version()
    assert installed not in ("", "sconosciuta")
    as_numbers = lambda v: tuple(int(p) for p in v.split("."))  # metadata writes 2026.8.19, yt-dlp 2026.08.19
    assert as_numbers(updater.running_version()) == as_numbers(installed)


def test_window_shows_engine_version(qapp):
    from src.ui.main_window import MainWindow

    assert updater.running_version() in MainWindow().engine_label.text()


def test_frozen_app_explains_instead_of_updating(qapp, monkeypatch):
    from src.ui.main_window import MainWindow

    shown = []
    monkeypatch.setattr(QMessageBox, "information", staticmethod(lambda *a, **k: shown.append(a[2])))
    monkeypatch.setattr(updater, "is_frozen", lambda: True)
    started = []
    monkeypatch.setattr("src.ui.main_window.UpdateWorker", lambda: started.append(1))
    w = MainWindow()
    w.update_engine()
    assert started == [] and "nuova versione del programma" in shown[0]


def test_update_is_refused_while_a_download_runs(qapp, monkeypatch):
    from src.ui.main_window import MainWindow

    shown = []
    monkeypatch.setattr(QMessageBox, "information", staticmethod(lambda *a, **k: shown.append(a[2])))
    w = MainWindow()
    monkeypatch.setattr(w.download_widget, "is_busy", lambda: True)
    w.update_engine()
    assert "Aspetta" in shown[0] and w.action_update.isEnabled()


def test_update_runs_in_a_worker_and_reports(qapp, monkeypatch):
    from src.ui import worker as worker_module
    from src.ui.main_window import MainWindow

    shown = []
    monkeypatch.setattr(QMessageBox, "information", staticmethod(lambda *a, **k: shown.append(a[2])))
    monkeypatch.setattr(updater, "update_ytdlp", lambda: UpdateResult(True, "1.0", "2.0", ""))
    w = MainWindow()
    w.update_engine()
    assert not w.action_update.isEnabled()  # locked while updating
    assert wait_until(qapp, lambda: bool(shown))
    assert "da 1.0 a 2.0" in shown[0] and "Riavvia" in shown[0]
    assert w.action_update.isEnabled()
    w._update_tracker.wait_all(3000)


def test_update_failure_is_shown(qapp, monkeypatch):
    from src.ui.main_window import MainWindow

    shown = []
    monkeypatch.setattr(QMessageBox, "warning", staticmethod(lambda *a, **k: shown.append(a[2])))
    monkeypatch.setattr(updater, "update_ytdlp", lambda: UpdateResult(False, "1.0", "1.0", "Aggiornamento non riuscito: rete"))
    w = MainWindow()
    w.update_engine()
    assert wait_until(qapp, lambda: bool(shown))
    assert "rete" in shown[0]
    w._update_tracker.wait_all(3000)
