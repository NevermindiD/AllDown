import os
import subprocess
import sys

from src.core.media_processor import MediaProcessor
from src.core.proc import run_silent, silent_kwargs


def test_run_silent_survives_undecodable_output():
    res = run_silent([sys.executable, "-c", "import sys; sys.stdout.buffer.write(b'\\x81\\x8d\\x8f ok')"])
    assert res.returncode == 0
    assert res.stdout.endswith("ok")


def test_run_silent_does_not_raise_on_failure():
    assert run_silent([sys.executable, "-c", "raise SystemExit(3)"]).returncode == 3


def test_silent_kwargs_off_windows_only_closes_stdin():
    if os.name != "nt":
        assert silent_kwargs() == {"stdin": subprocess.DEVNULL}


def test_child_never_waits_for_keyboard_input():
    # under pythonw.exe there is no console: a child reading stdin must get EOF at once, not hang
    res = run_silent([sys.executable, "-c", "import sys; print(repr(sys.stdin.read()))"], timeout=10)
    assert res.stdout.strip() == "''"


def test_unicode_and_spaces_in_file_names(tmp_path):
    ffmpeg = MediaProcessor.get_ffmpeg_path()
    folder = tmp_path / "cartella con spazi è à"
    folder.mkdir()
    src = folder / "prova àèì 日本 🎵.mp4"
    subprocess.run([ffmpeg, "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=duration=2:frequency=440", str(src.with_suffix(".mp3"))], check=True)
    mp3 = src.with_suffix(".mp3")
    info = MediaProcessor.get_media_info(str(mp3))
    assert info["exists"] and info["has_audio"]
    assert info["duration_seconds"] and 1.5 < info["duration_seconds"] < 2.5
    out = MediaProcessor.convert_media(str(mp3), str(folder / "uscita ñ 日本.wav"), "wav")
    assert os.path.getsize(out) > 1000
