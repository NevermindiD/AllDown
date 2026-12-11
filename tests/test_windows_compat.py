"""Windows behaviour simulated on any OS: locked files, MAX_PATH, localized Defender output."""
import os
import subprocess

import pytest

from src.core import security_guard as sg_module
from src.core.security_guard import SecurityAlertError, SecurityGuard
from src.utils import files
from src.utils.files import move_file, remove_file, title_budget


def _locked_for(n, real):
    """A stand-in for os.remove / shutil.move that fails with PermissionError n times (a Windows file lock)."""
    calls = {"n": 0}

    def fake(*args):
        calls["n"] += 1
        if calls["n"] <= n:
            raise PermissionError(13, "Il file è utilizzato da un altro processo")
        return real(*args)

    return fake, calls


def test_remove_file_waits_for_a_lock_to_go_away(tmp_path, monkeypatch):
    target = tmp_path / "video.mp4.part"
    target.write_bytes(b"x")
    fake, calls = _locked_for(2, os.remove)
    monkeypatch.setattr(files.os, "remove", fake)
    assert remove_file(str(target), delay=0) is True
    assert not target.exists() and calls["n"] == 3


def test_remove_file_gives_up_with_a_warning_not_an_exception(tmp_path, monkeypatch, caplog):
    target = tmp_path / "video.mp4"
    target.write_bytes(b"x")
    fake, _ = _locked_for(99, os.remove)
    monkeypatch.setattr(files.os, "remove", fake)
    assert remove_file(str(target), retries=3, delay=0) is False
    assert "Impossibile rimuovere" in caplog.text


def test_remove_file_of_a_missing_file_is_fine(tmp_path):
    assert remove_file(str(tmp_path / "missing")) is True


def test_move_file_waits_for_a_lock_to_go_away(tmp_path, monkeypatch):
    src, dst = tmp_path / "a.mp4", tmp_path / "b.quarantined"
    src.write_bytes(b"x")
    fake, _ = _locked_for(2, files.shutil.move)
    monkeypatch.setattr(files.shutil, "move", fake)
    move_file(str(src), str(dst), delay=0)
    assert dst.exists() and not src.exists()


def test_title_budget_keeps_windows_paths_under_max_path():
    deep = os.path.join(os.path.abspath(os.sep), "Users", "Mario Rossi", "Videos", *["cartella"] * 10, "Universal Video Downloader")
    budget = title_budget(deep, windows=True)
    assert len(os.path.abspath(deep)) + budget + len(" [dQw4w9WgXcQ] (1).f137.mp4.part") < 260
    assert title_budget(deep * 5, windows=True) == 32  # never an empty title
    assert title_budget(os.path.abspath(os.sep + "V"), windows=True) >= 190  # a short folder keeps nearly all the title
    assert title_budget(deep, windows=False) == 200


def test_download_name_uses_the_title_budget(tmp_path, monkeypatch):
    from tests.test_download_manager import FakeYDL
    from src.core import download_manager as dm_module
    from src.core.download_manager import DownloadManager
    from src.storage.history_manager import HistoryManager

    monkeypatch.setattr(dm_module.yt_dlp, "YoutubeDL", FakeYDL)
    monkeypatch.setattr(dm_module.SecurityGuard, "verify_downloaded_file", staticmethod(lambda p: (True, "ok")))
    monkeypatch.setattr(dm_module, "title_budget", lambda d: 77)
    manager = DownloadManager(HistoryManager(str(tmp_path / "h.db")), output_directory=str(tmp_path / "out"))
    manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert "%(title).77B [%(id)s]" in FakeYDL.last_opts["outtmpl"]


def test_defender_threat_is_caught_on_an_italian_windows(tmp_path, monkeypatch):
    clip = tmp_path / "clip.mp4"
    clip.write_bytes(b"\x00\x00\x00\x18ftypmp42" + b"\x00" * 64)
    italian = "Avvio della scansione...\nRilevate 1 minacce.\n"
    monkeypatch.setattr(SecurityGuard, "get_defender_path", classmethod(lambda cls: "MpCmdRun.exe"))
    monkeypatch.setattr(sg_module, "run_silent", lambda cmd, timeout=None: subprocess.CompletedProcess(cmd, 2, italian, ""))
    with pytest.raises(SecurityAlertError):
        SecurityGuard._scan_with_defender(str(clip))
    assert not clip.exists()  # moved to quarantine


def test_defender_clean_result_keeps_the_file(tmp_path, monkeypatch):
    clip = tmp_path / "clip.mp4"
    clip.write_bytes(b"x")
    monkeypatch.setattr(SecurityGuard, "get_defender_path", classmethod(lambda cls: "MpCmdRun.exe"))
    monkeypatch.setattr(sg_module, "run_silent", lambda cmd, timeout=None: subprocess.CompletedProcess(cmd, 0, "Nessuna minaccia", ""))
    SecurityGuard._scan_with_defender(str(clip))
    assert clip.exists()


@pytest.mark.parametrize("bat", ["avvia.bat", os.path.join("scripts", "build_windows.bat")])
def test_batch_files_use_crlf(bat):
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    with open(os.path.join(root, bat), "rb") as f:
        data = f.read()
    assert data.count(b"\n") == data.count(b"\r\n")  # LF-only lines make cmd.exe miss goto labels
