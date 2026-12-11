import os
import pathlib

from src.utils import opener


def _spy(monkeypatch):
    opened = []
    monkeypatch.setattr(opener.QDesktopServices, "openUrl", lambda url: opened.append(os.path.normpath(url.toLocalFile())) or True)
    return opened


def test_open_path_opens_existing_file(tmp_path, monkeypatch):
    opened = _spy(monkeypatch)
    f = tmp_path / "a b è.mp4"
    f.write_bytes(b"x")
    assert opener.open_path(str(f)) is True
    assert opened == [os.path.normpath(str(f))]


def test_open_path_ignores_missing_or_empty(tmp_path, monkeypatch):
    opened = _spy(monkeypatch)
    assert opener.open_path(str(tmp_path / "nope.mp4")) is False
    assert opener.open_path("") is False
    assert opened == []


def test_reveal_opens_the_containing_folder(tmp_path, monkeypatch):
    opened = _spy(monkeypatch)
    f = tmp_path / "clip.mp4"
    f.write_bytes(b"x")
    assert opener.reveal_in_folder(str(f)) is True
    assert opened == [os.path.normpath(str(tmp_path))]


def test_history_widget_buttons_use_the_helper(qapp, tmp_path, monkeypatch):
    from src.storage.history_manager import HistoryManager
    from src.ui.history_widget import HistoryWidget

    opened = _spy(monkeypatch)
    f = tmp_path / "done.mp4"
    f.write_bytes(b"x")
    w = HistoryWidget(HistoryManager(str(tmp_path / "h.db")))
    w._open_file(str(f))
    w._open_folder(str(f))
    assert opened == [os.path.normpath(str(f)), os.path.normpath(str(tmp_path))]


def test_no_windows_only_startfile_left_in_the_code():
    offenders = [str(p) for p in pathlib.Path("src").rglob("*.py") if "os.startfile" in p.read_text(encoding="utf-8")]
    assert offenders == []
