"""DownloadManager with a fake yt-dlp: no network, no real downloads."""
import os
import re

import pytest

from src.core import download_manager as dm_module
from src.core.download_manager import DownloadManager
from src.storage.history_manager import HistoryManager


class FakeYDL:
    """Stands in for yt_dlp.YoutubeDL; records the options it was built with."""
    last_opts = None
    info = {"id": "abc", "title": "Clip", "ext": "mp4"}
    final_name = "Clip [abc].mp4"      # file really produced
    report_requested = False           # whether info carries requested_downloads
    hook_calls = 0                     # how many "downloading" progress events to send before finishing

    def __init__(self, opts):
        FakeYDL.last_opts = opts
        self.opts = opts

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False

    def extract_info(self, url, download=True):
        path = os.path.join(os.path.dirname(self.opts["outtmpl"]), FakeYDL.final_name)
        for _ in range(FakeYDL.hook_calls):
            with open(path + ".part", "wb") as f:
                f.write(b"partial")
            for hook in self.opts["progress_hooks"]:
                hook({"status": "downloading", "filename": path, "downloaded_bytes": 1, "total_bytes": 10})
        with open(path, "wb") as f:
            f.write(b"\x00\x00\x00\x18ftypmp42" + b"\x00" * 64)
        info = dict(self.info)
        if FakeYDL.report_requested:
            info["requested_downloads"] = [{"filepath": path}]
        return info

    def prepare_filename(self, info):
        return os.path.join(os.path.dirname(self.opts["outtmpl"]), "Clip [abc].mp4")


@pytest.fixture
def manager(tmp_path, monkeypatch):
    monkeypatch.setattr(dm_module.yt_dlp, "YoutubeDL", FakeYDL)
    monkeypatch.setattr(dm_module.SecurityGuard, "verify_downloaded_file", staticmethod(lambda p: (True, "ok")))
    FakeYDL.last_opts = None
    FakeYDL.final_name = "Clip [abc].mp4"
    FakeYDL.report_requested = False
    FakeYDL.hook_calls = 0
    return DownloadManager(
        output_directory=str(tmp_path / "out"),
        history_manager=HistoryManager(str(tmp_path / "h.db")),
    )


def test_video_only_choice_does_not_extract_audio(manager):
    manager.download("https://example.com/v", format_id="136+bestaudio[ext=m4a]/136+bestaudio", kind="video")
    assert "postprocessors" not in FakeYDL.last_opts


def test_auto_best_does_not_extract_audio(manager):
    manager.download("https://example.com/v", format_id="bv*+ba/b", kind="auto_best")
    assert "postprocessors" not in FakeYDL.last_opts
    assert FakeYDL.last_opts["format_sort"][0] == "res"


def test_audio_extract_converts_to_mp3(manager):
    if not dm_module.MediaProcessor.get_ffmpeg_path():
        pytest.skip("FFmpeg required")
    manager.download("https://example.com/v", format_id="bestaudio/best", kind="audio_extract")
    pp = FakeYDL.last_opts["postprocessors"][0]
    assert pp["key"] == "FFmpegExtractAudio" and pp["preferredcodec"] == "mp3"


def test_final_path_comes_from_requested_downloads(manager):
    FakeYDL.final_name = "Clip [abc].mp3"  # prepare_filename would say .mp4
    FakeYDL.report_requested = True
    path = manager.download("https://example.com/v", format_id="bestaudio/best", kind="audio_extract")
    assert path.endswith("Clip [abc].mp3")
    assert os.path.exists(path)


def test_cancel_during_download_cleans_up_and_marks_history(manager, tmp_path):
    FakeYDL.hook_calls = 2
    seen = []

    def on_progress(p):
        seen.append(p.status)
        manager.cancel()  # user clicks "Annulla" after the first progress event

    with pytest.raises(dm_module.DownloadCancelledError):
        manager.download("https://example.com/v", format_id="b", kind="muxed", progress_callback=on_progress)

    assert os.listdir(tmp_path / "out") == []
    rec = manager.history_manager.get_history()[0]
    assert rec["status"] == "cancelled"
    assert seen[-1] == "cancelled"


def test_cancel_before_start_is_not_lost(manager):
    manager.cancel()
    with pytest.raises(dm_module.DownloadCancelledError):
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert FakeYDL.last_opts is None


def test_cleanup_removes_all_streams_and_fragments_but_nothing_else(manager, tmp_path, monkeypatch):
    out = tmp_path / "out"
    out.mkdir(exist_ok=True)
    keep = out / "other video.mp4"
    keep.write_bytes(b"keep me")
    video = out / "Clip [abc].f137.mp4"
    audio = out / "Clip [abc].f140.m4a"
    video.write_bytes(b"done video stream")
    (out / "Clip [abc].f140.m4a.part").write_bytes(b"x")
    (out / "Clip [abc].f140.m4a.part-Frag3").write_bytes(b"x")
    (out / "Clip [abc].f140.m4a.ytdl").write_bytes(b"x")

    def fake_extract(self, url, download=True):
        for f in (video, audio):
            for hook in self.opts["progress_hooks"]:
                hook({"status": "finished" if f == video else "downloading", "filename": str(f)})
        raise RuntimeError("boom")

    monkeypatch.setattr(FakeYDL, "extract_info", fake_extract)
    with pytest.raises(dm_module.DownloadManagerError):
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert sorted(os.listdir(out)) == ["other video.mp4"]


def test_disk_space_requirement_scales_with_expected_size(manager, monkeypatch):
    from collections import namedtuple
    usage = namedtuple("usage", "total used free")
    monkeypatch.setattr(dm_module.shutil, "disk_usage", lambda p: usage(0, 0, 500 * 1024 * 1024))
    manager.download("https://example.com/v", format_id="b", kind="muxed", expected_bytes=100 * 1024 * 1024)  # fits
    with pytest.raises(dm_module.DownloadManagerError, match="Spazio su disco"):
        manager.download("https://example.com/v", format_id="b", kind="muxed", expected_bytes=600 * 1024 * 1024)


def test_yt_dlp_messages_go_to_logging_not_stdout(manager):
    manager.download("https://example.com/v", format_id="b", kind="muxed")
    opts = FakeYDL.last_opts
    assert "quiet" not in opts and "no_warnings" not in opts
    assert hasattr(opts["logger"], "warning")


def test_error_message_has_no_double_prefix(manager, monkeypatch):
    FakeYDL.report_requested = False
    monkeypatch.setattr(FakeYDL, "extract_info", lambda self, url, download=True: (_ for _ in ()).throw(RuntimeError("ERROR: HTTP Error 404: Not Found")))
    with pytest.raises(dm_module.DownloadManagerError) as ei:
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    msg = str(ei.value)
    assert msg.count("Errore") <= 1 and "Impossibile completare" not in msg


def test_missing_output_file_error_is_not_retranslated(manager, monkeypatch):
    monkeypatch.setattr(dm_module.os.path, "exists", lambda p: False)
    with pytest.raises(dm_module.DownloadManagerError) as ei:
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert str(ei.value) == "Il file scaricato non è stato trovato sul disco."


def _run_with_events(manager, monkeypatch, events):
    def fake_extract(self, url, download=True):
        for e in events:
            for hook in self.opts["progress_hooks"]:
                hook(e)
        path = os.path.join(os.path.dirname(self.opts["outtmpl"]), "Clip [abc].mp4")
        open(path, "wb").write(b"x" * 64)
        return {"id": "abc", "title": "Clip", "ext": "mp4"}

    monkeypatch.setattr(FakeYDL, "extract_info", fake_extract)
    monkeypatch.setattr(dm_module, "MIN_PROGRESS_INTERVAL", 0.0)
    got = []
    manager.download("https://example.com/v", format_id="b", kind="muxed", progress_callback=got.append)
    return got


def test_two_streams_give_monotonic_percent_and_late_finalization(manager, monkeypatch):
    two = {"requested_formats": [{}, {}]}
    video = {"vcodec": "avc1", "acodec": "none", **two}
    audio = {"vcodec": "none", "acodec": "mp4a", **two}
    events = [
        {"status": "downloading", "filename": "v.mp4", "downloaded_bytes": 50, "total_bytes": 100, "info_dict": video},
        {"status": "finished", "filename": "v.mp4", "info_dict": video},
        {"status": "downloading", "filename": "a.m4a", "downloaded_bytes": 50, "total_bytes": 100, "info_dict": audio},
        {"status": "finished", "filename": "a.m4a", "info_dict": audio},
    ]
    got = _run_with_events(manager, monkeypatch, events)
    downloading = [p for p in got if p.status == "downloading"]
    assert [round(p.percent) for p in downloading] == [25, 75]
    assert "Video 1/2" in downloading[0].message and "Audio 2/2" in downloading[1].message
    assert [p.status for p in got].count("processing") == 1  # only after the last stream


def test_unknown_total_reports_indeterminate_percent(manager, monkeypatch):
    events = [{"status": "downloading", "filename": "v.mp4", "downloaded_bytes": 2048, "info_dict": {}}]
    got = _run_with_events(manager, monkeypatch, events)
    assert got[0].percent == -1.0


def test_progress_updates_are_throttled(manager, monkeypatch):
    def fake_extract(self, url, download=True):
        for i in range(200):
            for hook in self.opts["progress_hooks"]:
                hook({"status": "downloading", "filename": "v.mp4", "downloaded_bytes": i, "total_bytes": 200, "info_dict": {}})
        path = os.path.join(os.path.dirname(self.opts["outtmpl"]), "Clip [abc].mp4")
        open(path, "wb").write(b"x" * 64)
        return {"id": "abc", "title": "Clip", "ext": "mp4"}

    monkeypatch.setattr(FakeYDL, "extract_info", fake_extract)
    got = []
    manager.download("https://example.com/v", format_id="b", kind="muxed", progress_callback=got.append)
    assert len([p for p in got if p.status == "downloading"]) < 20


def test_security_block_is_recorded_as_blocked(manager, monkeypatch):
    from src.core.security_guard import SecurityAlertError

    def block(path):
        raise SecurityAlertError("ALLARME SICUREZZA: prova")

    monkeypatch.setattr(dm_module.SecurityGuard, "verify_downloaded_file", staticmethod(block))
    with pytest.raises(dm_module.DownloadManagerError):
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    rec = manager.history_manager.get_history()[0]
    assert rec["status"] == "blocked" and "ALLARME" in rec["error_message"]


def test_name_suffix_and_overwrite_reach_yt_dlp(manager):
    manager.download("https://example.com/v", format_id="b", kind="muxed", overwrite=True, name_suffix=" (1)")
    opts = FakeYDL.last_opts
    assert re.search(r"%\(title\)\.\d+B \[%\(id\)s\] \(1\)\.%\(ext\)s$", opts["outtmpl"])
    assert opts["overwrites"] is True


def test_cookiefile_reaches_yt_dlp(manager, tmp_path):
    cookie_file = tmp_path / "cookies.txt"
    cookie_file.write_text("# Netscape HTTP Cookie File\n")
    manager.download("https://example.com/v", format_id="b", kind="muxed", cookiefile=str(cookie_file))
    assert FakeYDL.last_opts["cookiefile"] == str(cookie_file)


def test_by_default_an_existing_file_is_kept(manager):
    manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert FakeYDL.last_opts["overwrites"] is False
    assert re.search(r"%\(title\)\.\d+B \[%\(id\)s\]\.%\(ext\)s$", FakeYDL.last_opts["outtmpl"])


def _fail_after_partial(monkeypatch, message, out):
    def fake_extract(self, url, download=True):
        part = out / "Clip [abc].mp4.part"
        part.write_bytes(b"half downloaded")
        done = out / "Clip [abc].f137.mp4"
        done.write_bytes(b"finished video stream")
        for f in (done, part):
            for hook in self.opts["progress_hooks"]:
                hook({"status": "downloading", "filename": str(f.with_suffix("") if f == part else f), "info_dict": {}})
        raise RuntimeError(message)

    monkeypatch.setattr(FakeYDL, "extract_info", fake_extract)


def test_network_failure_keeps_partial_files_for_resuming(manager, tmp_path, monkeypatch):
    out = tmp_path / "out"
    _fail_after_partial(monkeypatch, "ERROR: unable to download video data: The read operation timed out", out)
    with pytest.raises(dm_module.DownloadManagerError) as ei:
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert "riprende da dove si era fermato" in str(ei.value)
    assert sorted(os.listdir(out)) == ["Clip [abc].f137.mp4", "Clip [abc].mp4.part"]
    assert manager.history_manager.get_history()[0]["status"] == "failed"


def test_permanent_failure_still_cleans_up(manager, tmp_path, monkeypatch):
    out = tmp_path / "out"
    _fail_after_partial(monkeypatch, "ERROR: Video unavailable", out)
    with pytest.raises(dm_module.DownloadManagerError):
        manager.download("https://example.com/v", format_id="b", kind="muxed")
    assert os.listdir(out) == []


def test_cancel_removes_partial_files_even_after_network_trouble(manager, tmp_path):
    FakeYDL.hook_calls = 2

    def cancel_on_first(p):
        manager.cancel()

    with pytest.raises(dm_module.DownloadCancelledError):
        manager.download("https://example.com/v", format_id="b", kind="muxed", progress_callback=cancel_on_first)
    assert os.listdir(tmp_path / "out") == []


def test_successful_download_updates_history_and_reports_completion(manager, tmp_path):
    seen = []
    path = manager.download("https://example.com/v", title="Clip", platform="Web", format_id="b", kind="muxed",
                            progress_callback=seen.append)
    assert os.path.isfile(path) and path.startswith(str(tmp_path / "out"))
    rec = manager.history_manager.get_history()[0]
    assert rec["status"] == "completed" and rec["file_path"] == path and rec["file_size"] == os.path.getsize(path)
    assert rec["title"] == "Clip" and rec["platform"] == "Web"
    assert seen[-1].status == "completed"


def test_real_security_guard_quarantines_a_disguised_executable(tmp_path, monkeypatch):
    """No mocking of the guard: an 'mp4' that is really an executable ends in quarantine, flagged 'blocked'."""
    from src.config import quarantine_dir

    class EvilYDL(FakeYDL):
        def extract_info(self, url, download=True):
            path = os.path.join(os.path.dirname(self.opts["outtmpl"]), "Clip [abc].mp4")
            with open(path, "wb") as f:
                f.write(b"MZ\x90\x00 pretend windows executable")
            return {"id": "abc", "title": "Clip", "ext": "mp4"}

    monkeypatch.setattr(dm_module.yt_dlp, "YoutubeDL", EvilYDL)
    dm = DownloadManager(output_directory=str(tmp_path / "out"), history_manager=HistoryManager(str(tmp_path / "h.db")))
    with pytest.raises(dm_module.DownloadManagerError, match="eseguibile"):
        dm.download("https://example.com/v", format_id="b", kind="muxed")
    assert os.listdir(tmp_path / "out") == []
    assert len(os.listdir(quarantine_dir())) == 1
    assert dm.history_manager.get_history()[0]["status"] == "blocked"


def test_folder_with_spaces_and_accents(tmp_path, monkeypatch):
    monkeypatch.setattr(dm_module.yt_dlp, "YoutubeDL", FakeYDL)
    monkeypatch.setattr(dm_module.SecurityGuard, "verify_downloaded_file", staticmethod(lambda p: (True, "ok")))
    folder = tmp_path / "Video più belli – è à ñ 日本"
    dm = DownloadManager(output_directory=str(folder), history_manager=HistoryManager(str(tmp_path / "h.db")))
    path = dm.download("https://example.com/v", format_id="b", kind="muxed")
    assert os.path.dirname(path) == str(folder) and os.path.isfile(path)
