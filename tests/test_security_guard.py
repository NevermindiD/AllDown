import os
import subprocess
import tempfile
import pytest
from src.core.media_processor import MediaProcessor
from src.core.security_guard import SecurityGuard, SecurityAlertError


@pytest.fixture(scope="session")
def sample_video_path(tmp_path_factory):
    """Generates a real 1-second test MP4 video using FFmpeg for authentic security checks."""
    ffmpeg = MediaProcessor.get_ffmpeg_path()
    assert ffmpeg is not None, "FFmpeg required for test suite"

    temp_dir = tmp_path_factory.mktemp("media")
    video_file = os.path.join(temp_dir, "sample_clean.mp4")

    cmd = [
        ffmpeg, "-y",
        "-f", "lavfi",
        "-i", "testsrc=duration=1:size=64x64:rate=1",
        "-c:v", "libx264",
        video_file
    ]
    subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    return video_file


def test_security_guard_valid_mp4(sample_video_path):
    ok, msg = SecurityGuard.verify_downloaded_file(sample_video_path)
    assert ok is True
    assert "sicuro" in msg.lower()
    assert os.path.exists(sample_video_path)


def test_security_guard_blocks_executable_disguised_as_mp4():
    with tempfile.TemporaryDirectory() as tmpdir:
        file_path = os.path.join(tmpdir, "fake_clip.mp4")
        with open(file_path, "wb") as f:
            f.write(b"MZ\x90\x00\x03\x00\x00\x00This is a malware disguised")

        with pytest.raises(SecurityAlertError, match="ALLARME SICUREZZA"):
            SecurityGuard.verify_downloaded_file(file_path)

        assert not os.path.exists(file_path)


def test_security_guard_blocks_double_extension():
    with tempfile.TemporaryDirectory() as tmpdir:
        file_path = os.path.join(tmpdir, "safe_clip.mp4.exe")
        with open(file_path, "wb") as f:
            f.write(b"malicious payload")

        with pytest.raises(SecurityAlertError, match="estensione pericolosa"):
            SecurityGuard.verify_downloaded_file(file_path)

        assert not os.path.exists(file_path)


def test_blocked_file_is_quarantined_not_destroyed(tmp_path):
    from src.config import quarantine_dir

    file_path = tmp_path / "fake_clip.mp4"
    file_path.write_bytes(b"MZ\x90\x00 pretend executable")
    with pytest.raises(SecurityAlertError):
        SecurityGuard.verify_downloaded_file(str(file_path))
    assert not file_path.exists()
    kept = [f for f in os.listdir(quarantine_dir()) if f.endswith(".quarantined")]
    assert len(kept) == 1 and "fake_clip.mp4" in kept[0]
    with open(os.path.join(quarantine_dir(), kept[0]), "rb") as f:
        assert f.read().startswith(b"MZ")


def test_two_blocked_files_with_the_same_name_do_not_overwrite_each_other(tmp_path):
    from src.config import quarantine_dir

    for i in range(2):
        p = tmp_path / "same.mp4"
        p.write_bytes(b"MZ" + bytes([i]))
        with pytest.raises(SecurityAlertError):
            SecurityGuard.verify_downloaded_file(str(p))
    assert len(os.listdir(quarantine_dir())) == 2


# (extension, ffmpeg arguments that produce a tiny valid file of that kind)
_V = ["-f", "lavfi", "-i", "testsrc=duration=1:size=176x144:rate=5", "-f", "lavfi", "-i", "sine=duration=1"]
_A = ["-f", "lavfi", "-i", "sine=duration=1"]
EXTENSION_RECIPES = {
    ".mp4": _V + ["-c:v", "libx264", "-c:a", "aac", "-f", "mp4"],
    ".m4v": _V + ["-c:v", "libx264", "-c:a", "aac", "-f", "mp4"],
    ".mov": _V + ["-c:v", "libx264", "-c:a", "aac", "-f", "mov"],
    ".3gp": _V + ["-c:v", "h263", "-c:a", "aac", "-f", "3gp"],
    ".mkv": _V + ["-c:v", "libx264", "-c:a", "aac", "-f", "matroska"],
    ".webm": _V + ["-c:v", "libvpx-vp9", "-c:a", "libopus", "-f", "webm"],
    ".avi": _V + ["-c:v", "mpeg4", "-c:a", "libmp3lame", "-f", "avi"],
    ".flv": _V + ["-c:v", "flv", "-c:a", "libmp3lame", "-f", "flv"],
    ".ts": _V + ["-c:v", "libx264", "-c:a", "aac", "-f", "mpegts"],
    ".m4a": _A + ["-c:a", "aac", "-f", "ipod"],
    ".m4b": _A + ["-c:a", "aac", "-f", "ipod"],
    ".mp3": _A + ["-c:a", "libmp3lame"],
    ".aac": _A + ["-c:a", "aac", "-f", "adts"],
    ".flac": _A + ["-c:a", "flac"],
    ".wav": _A + ["-c:a", "pcm_s16le"],
    ".ogg": _A + ["-c:a", "libvorbis"],
    ".opus": _A + ["-c:a", "libopus"],
    ".weba": _A + ["-c:a", "libopus", "-f", "webm"],
    ".mka": _A + ["-c:a", "flac", "-f", "matroska"],
}


def make_media(tmp_path, ext, extra=()):
    ffmpeg = MediaProcessor.get_ffmpeg_path()
    out = str(tmp_path / f"clip{ext}")
    cmd = [ffmpeg, "-y", "-loglevel", "error", *EXTENSION_RECIPES[ext], *extra, out]
    res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if res.returncode != 0:
        pytest.skip(f"this FFmpeg build cannot produce {ext}: {res.stderr.decode(errors='replace')[-120:]}")
    return out


def test_recipes_cover_the_whole_whitelist():
    assert set(EXTENSION_RECIPES) == SecurityGuard.SAFE_MEDIA_EXTENSIONS


@pytest.mark.parametrize("ext", sorted(EXTENSION_RECIPES))
def test_every_whitelisted_media_type_made_by_ffmpeg_passes(tmp_path, ext):
    path = make_media(tmp_path, ext)
    ok, _ = SecurityGuard.verify_downloaded_file(path)
    assert ok and os.path.exists(path)


def test_mpeg_ts_saved_as_mp4_is_accepted(tmp_path):
    ts = make_media(tmp_path, ".ts")
    mp4 = str(tmp_path / "hls.mp4")
    os.rename(ts, mp4)
    assert SecurityGuard.verify_downloaded_file(mp4)[0] is True


def test_dots_in_the_title_do_not_trigger_the_double_extension_rule(tmp_path):
    src = make_media(tmp_path, ".mp3")
    tricky = str(tmp_path / "Tutorial Foo.zip.exe tips.mp3")
    os.rename(src, tricky)
    assert SecurityGuard.verify_downloaded_file(tricky)[0] is True


def test_legit_file_mentioning_powershell_in_its_metadata_is_not_blocked(tmp_path):
    path = make_media(tmp_path, ".mp4", extra=["-metadata", "comment=run powershell.exe -enc or cmd.exe /c, see <script>"])
    assert SecurityGuard.verify_downloaded_file(path)[0] is True


def test_elf_executable_disguised_as_media_is_blocked(tmp_path):
    p = tmp_path / "linux_malware.mp3"
    p.write_bytes(b"\x7fELF\x02\x01\x01" + b"\x00" * 64)
    with pytest.raises(SecurityAlertError, match="ALLARME"):
        SecurityGuard.verify_downloaded_file(str(p))
    assert not p.exists()


def test_signature_must_match_the_extension(tmp_path):
    p = tmp_path / "liar.flac"
    p.write_bytes(b"OggS" + b"\x00" * 64)
    with pytest.raises(SecurityAlertError, match="firma binaria"):
        SecurityGuard.verify_downloaded_file(str(p))


def test_demux_check_decodes_only_the_start(tmp_path, monkeypatch):
    from src.core import security_guard as sg

    path = make_media(tmp_path, ".mp4")
    seen = []
    real = sg.run_silent
    monkeypatch.setattr(sg, "run_silent", lambda cmd, timeout=None, **kw: seen.append((cmd, timeout)) or real(cmd, timeout=timeout, **kw))
    SecurityGuard.verify_downloaded_file(path)
    cmd, timeout = seen[0]
    assert "-t" in cmd and cmd[cmd.index("-t") + 1] == str(sg.DEMUX_PROBE_SECONDS)
    assert timeout == sg.DEMUX_TIMEOUT


def test_demux_timeout_is_logged_not_silent(tmp_path, monkeypatch, caplog):
    from src.core import security_guard as sg

    path = make_media(tmp_path, ".mp4")

    def slow(cmd, timeout=None, **kw):
        raise subprocess.TimeoutExpired(cmd, timeout)

    monkeypatch.setattr(sg, "run_silent", slow)
    with caplog.at_level("WARNING"):
        assert SecurityGuard.verify_downloaded_file(path)[0] is True
    assert any("scaduto" in r.message for r in caplog.records)


def test_truncated_mp4_without_moov_is_rejected(tmp_path):
    path = make_media(tmp_path, ".mp4", extra=["-movflags", "+faststart"])
    data = open(path, "rb").read()
    open(path, "wb").write(data[:40])  # keeps ftyp, loses the rest
    with pytest.raises(SecurityAlertError, match="decodificabile"):
        SecurityGuard.verify_downloaded_file(path)


def test_mp4_cut_in_the_middle_of_the_video_data_is_rejected(tmp_path):
    path = make_media(tmp_path, ".mp4", extra=["-movflags", "+faststart"])
    data = open(path, "rb").read()
    open(path, "wb").write(data[: len(data) // 3])
    with pytest.raises(SecurityAlertError, match="decodificabile"):
        SecurityGuard.verify_downloaded_file(path)
