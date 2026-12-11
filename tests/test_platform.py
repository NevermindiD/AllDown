import os

from src.core import media_processor
from src.core.security_guard import SecurityGuard
from src.ui.main_window import DARK_STYLESHEET


def test_defender_is_only_looked_for_on_windows():
    SecurityGuard._cached_defender_path = None
    if os.name != "nt":
        assert SecurityGuard.get_defender_path() is None


def test_local_ffmpeg_name_follows_the_platform():
    assert media_processor.LOCAL_FFMPEG_NAME == ("ffmpeg.exe" if os.name == "nt" else "ffmpeg")


def test_stylesheet_does_not_force_a_windows_font():
    assert "Segoe UI" not in DARK_STYLESHEET


def test_security_banner_is_honest(qapp):
    from src.ui.main_window import MainWindow

    text = MainWindow().download_widget.shield_label.text()
    assert "Non sostituisce un antivirus" in text
    assert "in tempo reale" not in text and "Potenziato" not in text
    if os.name != "nt":
        assert "Defender" not in text


def test_completion_message_does_not_claim_absence_of_threats():
    import pathlib

    source = pathlib.Path("src/ui/download_widget.py").read_text()
    assert "Nessuna minaccia" not in source
