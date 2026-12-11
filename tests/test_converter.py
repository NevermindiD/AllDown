"""Unit and integration tests for the media converter module and ConverterWidget."""
import os
import subprocess
import pytest
from PySide6.QtWidgets import QApplication
from PySide6.QtCore import Qt
from PySide6.QtGui import QKeyEvent

from src.core.media_processor import MediaProcessor
from src.ui.converter_widget import ConverterWidget
from src.storage.history_manager import HistoryManager


@pytest.fixture
def sample_video(tmp_path):
    """Creates a lightweight 2-second valid MP4 video for conversion testing."""
    ffmpeg = MediaProcessor.get_ffmpeg_path()
    assert ffmpeg is not None, "FFmpeg must be available for testing"

    out_file = str(tmp_path / "sample_video.mp4")
    cmd = [
        ffmpeg, "-y",
        "-f", "lavfi", "-i", "testsrc=duration=2:size=320x240:rate=10",
        "-f", "lavfi", "-i", "sine=duration=2:frequency=440",
        "-c:v", "libx264", "-c:a", "aac",
        out_file
    ]
    res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    assert res.returncode == 0
    assert os.path.exists(out_file)
    return out_file


def test_media_info_and_duration_extraction(sample_video):
    duration = MediaProcessor.get_media_duration(sample_video)
    assert duration is not None
    assert 1.5 <= duration <= 2.5

    info = MediaProcessor.get_media_info(sample_video)
    assert info["exists"] is True
    assert info["has_video"] is True
    assert info["has_audio"] is True
    assert "sample_video.mp4" in info["file_name"]
    assert "00:02" in info["duration_formatted"] or "02" in info["duration_formatted"]


def test_convert_mp4_to_mp3(sample_video, tmp_path):
    out_mp3 = str(tmp_path / "converted_audio.mp3")

    progress_updates = []
    def on_prog(pct, msg):
        progress_updates.append((pct, msg))

    res_path = MediaProcessor.convert_media(
        input_path=sample_video,
        output_path=out_mp3,
        target_format="mp3",
        audio_bitrate="192k",
        progress_callback=on_prog
    )

    assert os.path.exists(res_path)
    assert os.path.getsize(res_path) > 1000
    assert len(progress_updates) > 0
    assert progress_updates[-1][0] == 100.0

    # Verify extracted MP3 has audio and no video
    audio_info = MediaProcessor.get_media_info(res_path)
    assert audio_info["has_audio"] is True
    assert audio_info["has_video"] is False


def test_converter_widget_lifecycle(qapp, sample_video, tmp_path, settings):
    db_path = str(tmp_path / "test_history.db")
    hm = HistoryManager(db_path)
    cw = ConverterWidget(history_manager=hm, settings=settings)

    # Initial state: button disabled
    assert cw.btn_convert.isEnabled() is False
    assert cw.current_file_info is None

    # Load source file
    cw.load_file(sample_video)
    assert cw.wait_for_probe()
    assert cw.current_file_info is not None
    assert cw.btn_convert.isEnabled() is True
    assert "sample_video.mp4" in cw.info_title_label.text()

    # Default mode is audio extraction to mp3
    assert cw.radio_audio.isChecked() is True
    assert cw.target_format_combo.currentData() == "mp3"
    out_preview = cw._get_output_filepath()
    assert out_preview.endswith(".mp3")

    # Switch to video mode
    cw.radio_video.setChecked(True)
    assert cw.target_format_combo.currentData() == "mp4"
    assert cw._get_output_filepath().endswith(".mp4")

    # Switch back to audio mode
    cw.radio_audio.setChecked(True)
    assert cw._get_output_filepath().endswith(".mp3")


def test_converter_widget_enter_key(qapp, sample_video, monkeypatch, history, settings):
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.load_file(sample_video)
    assert cw.wait_for_probe()

    conversion_started = False
    def mock_start():
        nonlocal conversion_started
        conversion_started = True

    monkeypatch.setattr(cw, "_start_conversion", mock_start)

    # Press Enter via QKeyEvent on widget
    ev_return = QKeyEvent(QKeyEvent.KeyPress, Qt.Key_Return, Qt.NoModifier)
    qapp.sendEvent(cw.btn_convert, ev_return)
    assert conversion_started is True


def test_conversion_does_not_deadlock_when_ffmpeg_floods_stderr(tmp_path, monkeypatch):
    """ffmpeg writing >64 KB to stderr must not block the progress loop (ANALISI M1)."""
    import sys
    import threading

    script = tmp_path / "fake_ffmpeg.py"
    script.write_text(
        "import sys\n"
        "out = sys.argv[-1]\n"
        "if out == '-':\n"
        "    sys.stderr.write('  Duration: 00:00:10.00, start: 0\\n'); sys.exit(0)\n"
        "for _ in range(3000):\n"
        "    sys.stderr.write('x' * 100 + '\\n')\n"
        "sys.stderr.flush()\n"
        "print('out_time_us=1000000'); print('progress=end'); sys.stdout.flush()\n"
        "open(out, 'wb').write(b'data')\n"
    )
    if sys.platform == "win32":
        fake = tmp_path / "fake_ffmpeg.cmd"
        fake.write_text(f'@"{sys.executable}" "{script}" %*\n')
    else:
        fake = tmp_path / "fake ffmpeg"  # wrapper: shebangs cannot hold paths with spaces
        fake.write_text('#!/bin/sh\nexec "%s" "%s" "$@"\n' % (sys.executable, script))
        fake.chmod(0o755)
    monkeypatch.setattr(MediaProcessor, "get_ffmpeg_path", classmethod(lambda cls: str(fake)))
    src = tmp_path / "in.mp4"
    src.write_bytes(b"x")
    result = {}

    def run():
        result["path"] = MediaProcessor.convert_media(str(src), str(tmp_path / "out.mp3"), "mp3")

    t = threading.Thread(target=run, daemon=True)
    t.start()
    t.join(20)
    assert not t.is_alive(), "convert_media deadlocked on a full stderr pipe"
    assert os.path.exists(result["path"])


def test_probe_reads_only_the_header(sample_video, monkeypatch):
    """get_media_info must not decode the whole file: no `-f null` and a short timeout (ANALISI M2)."""
    from src.core import media_processor as mp

    calls = []
    real = mp.run_silent

    def spy(cmd, timeout=None, **kw):
        calls.append((cmd, timeout))
        return real(cmd, timeout=timeout, **kw)

    monkeypatch.setattr(mp, "run_silent", spy)
    info = MediaProcessor.get_media_info(sample_video)
    assert info["has_video"] and info["has_audio"] and info["duration_seconds"]
    cmd, timeout = calls[0]
    assert "-f" not in cmd and "null" not in cmd
    assert timeout is not None and timeout <= 5


def test_choosing_a_file_does_not_probe_in_the_ui_thread(qapp, sample_video, monkeypatch, history, settings):
    import threading

    threads = []
    real = MediaProcessor.get_media_info.__func__

    def spy(cls, path):
        threads.append(threading.current_thread())
        return real(cls, path)

    monkeypatch.setattr(MediaProcessor, "get_media_info", classmethod(spy))
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.load_file(sample_video)
    assert cw.wait_for_probe()
    assert threads and all(t is not threading.main_thread() for t in threads)
    assert cw.btn_convert.isEnabled()


def test_stale_probe_result_is_ignored(qapp, sample_video, history, settings):
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.file_input.setText(sample_video)
    stale_token = cw._probe_token
    cw.file_input.setText("")  # user cleared the field before the result arrived
    cw._on_probe_done(sample_video, stale_token, {"file_name": "x", "file_size_formatted": "1 B",
                                                   "duration_formatted": "00:01", "summary": "s"})
    assert cw.current_file_info is None and not cw.btn_convert.isEnabled()


def test_convert_never_overwrites_by_default(sample_video, tmp_path):
    out = tmp_path / "exists.mp3"
    out.write_bytes(b"precious")
    with pytest.raises(Exception):
        MediaProcessor.convert_media(sample_video, str(out), "mp3")
    assert out.read_bytes() == b"precious"
    MediaProcessor.convert_media(sample_video, str(out), "mp3", overwrite=True)
    assert out.read_bytes() != b"precious"


@pytest.mark.parametrize("choice", ["cancel", "rename", "replace"])
def test_widget_asks_before_replacing_existing_output(qapp, sample_video, tmp_path, monkeypatch, choice, history, settings):
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.dest_folder_input.setText(str(tmp_path))
    cw.load_file(sample_video)
    assert cw.wait_for_probe()
    existing = tmp_path / "sample_video.mp3"
    existing.write_bytes(b"precious")
    monkeypatch.setattr(cw, "_ask_existing_output", lambda path: choice)
    started = []
    monkeypatch.setattr(ConverterWidget, "_on_conversion_finished", lambda self, p: started.append(p))
    cw._start_conversion()
    if choice == "cancel":
        assert cw.conversion_worker is None and existing.read_bytes() == b"precious"
        return
    cw.conversion_worker.wait(30000)
    qapp.processEvents()
    if choice == "rename":
        assert existing.read_bytes() == b"precious"
        assert cw.conversion_worker.output_path.endswith("sample_video (1).mp3")
    else:
        assert existing.read_bytes() != b"precious"


def test_modes_follow_the_streams_of_the_selected_file(qapp, tmp_path, history, settings):
    ffmpeg = MediaProcessor.get_ffmpeg_path()
    audio_only = str(tmp_path / "solo_audio.mp3")
    subprocess.run([ffmpeg, "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=duration=1", audio_only], check=True)
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.load_file(audio_only)
    assert cw.wait_for_probe()
    assert cw.radio_video.isEnabled() is False
    assert cw.radio_audio.isEnabled() and cw.radio_audio.isChecked()
