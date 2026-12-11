"""Format parsing: what the user can pick and what each choice means (ANALISI D1, D2, D3)."""
import pytest

from src.core.video_analyzer import VideoAnalyzer

# yt-dlp lists formats from worst to best
RAW_FORMATS = [
    {"format_id": "139", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.5", "tbr": 48},
    {"format_id": "140", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "tbr": 129},
    {"format_id": "18", "ext": "mp4", "vcodec": "avc1.42001E", "acodec": "mp4a.40.2", "height": 360, "tbr": 500},
    {"format_id": "135", "ext": "mp4", "vcodec": "avc1.4d401f", "acodec": "none", "height": 480, "tbr": 600},
    {"format_id": "136", "ext": "mp4", "vcodec": "avc1.4d401f", "acodec": "none", "height": 720, "tbr": 1000},
    {"format_id": "398", "ext": "mp4", "vcodec": "av01.0.05M.08", "acodec": "none", "height": 720, "tbr": 1500},
    {"format_id": "sb0", "ext": "mhtml", "vcodec": "none", "acodec": "none", "format_note": "storyboard"},
]


@pytest.fixture
def formats():
    return VideoAnalyzer()._parse_formats(RAW_FORMATS)


def by_kind(formats, kind):
    return [f for f in formats if f.kind == kind]


def test_automatic_entries_come_first(formats):
    assert formats[0].kind == "auto_best"
    assert formats[1].kind == "audio_extract"


def test_video_only_format_is_not_treated_as_audio_extraction(formats):
    video = by_kind(formats, "video")
    assert video, "video-only formats must have kind 'video'"
    for f in video:
        assert f.is_video
        assert f.kind != "audio_extract"


def test_audio_only_keeps_best_variant(formats):
    audio = by_kind(formats, "audio")
    assert len(audio) == 1
    assert audio[0].tbr == 129
    assert audio[0].format_id == "140"


def test_video_dedup_keeps_best_bitrate_per_codec(formats):
    v720 = [f for f in by_kind(formats, "video") if f.height == 720]
    assert {f.tbr for f in v720} == {1000, 1500}
    assert len({f.codec_label for f in v720}) == 2


def test_video_selector_has_no_silent_best_fallback(formats):
    for f in by_kind(formats, "video"):
        assert f.format_id.startswith(("136+", "398+", "135+"))
        assert "/best" not in f.format_id
        assert "bestaudio[ext=m4a]" in f.format_id


def test_muxed_format_is_downloaded_as_is(formats):
    muxed = by_kind(formats, "muxed")
    assert [f.format_id for f in muxed] == ["18"]


def test_storyboards_are_skipped(formats):
    assert all(f.format_id != "sb0" for f in formats)


def test_without_ffmpeg_only_single_file_choices_are_offered():
    formats = VideoAnalyzer()._parse_formats(RAW_FORMATS, ffmpeg_available=False)
    assert not any(f.kind in ("video", "audio_extract") for f in formats)
    assert formats[0].format_id == "b"
    assert "senza FFmpeg" in formats[0].display_name
    assert [f.format_id for f in formats if f.kind == "muxed"] == ["18"]
    assert any(f.kind == "audio" and "originale" in f.resolution for f in formats)


def test_with_ffmpeg_merge_and_conversion_are_offered(formats):
    assert any(f.kind == "video" for f in formats)
    assert any(f.kind == "audio_extract" for f in formats)


from src.core import video_analyzer as va_module
from src.core.video_analyzer import VideoAnalyzerError


def _analyze_with(monkeypatch, info, url="https://example.com/v"):
    class FakeYDL:
        def __init__(self, opts):
            pass

        def __enter__(self):
            return self

        def __exit__(self, *exc):
            return False

        def extract_info(self, url, download=False):
            return info

    monkeypatch.setattr(va_module.yt_dlp, "YoutubeDL", FakeYDL)
    return VideoAnalyzer().analyze(url)


def test_playlist_url_is_rejected(monkeypatch):
    with pytest.raises(VideoAnalyzerError, match="playlist"):
        _analyze_with(monkeypatch, {"_type": "playlist", "id": "PL1", "entries": [{}, {}]})


def test_live_stream_is_rejected(monkeypatch):
    with pytest.raises(VideoAnalyzerError, match="diretta"):
        _analyze_with(monkeypatch, {"id": "x", "title": "T", "is_live": True, "formats": RAW_FORMATS})


def test_drm_only_formats_are_rejected(monkeypatch):
    drm = [dict(f, has_drm=True) for f in RAW_FORMATS]
    with pytest.raises(VideoAnalyzerError, match="DRM"):
        _analyze_with(monkeypatch, {"id": "x", "title": "T", "formats": drm})


def test_drm_formats_are_filtered_out_when_others_exist(monkeypatch):
    mixed = [dict(RAW_FORMATS[2], has_drm=True)] + RAW_FORMATS[:2]
    meta = _analyze_with(monkeypatch, {"id": "x", "title": "T", "formats": mixed})
    assert all(f.format_id != "18" for f in meta.formats)


def test_known_platform_uses_url_detection_name(monkeypatch):
    info = {"id": "x", "title": "T", "extractor_key": "Youtube", "formats": RAW_FORMATS}
    meta = _analyze_with(monkeypatch, info, url="https://www.youtube.com/watch?v=x")
    assert meta.platform == "YouTube"


def test_unknown_platform_falls_back_to_extractor_name(monkeypatch):
    info = {"id": "x", "title": "T", "extractor_key": "SomeTube", "formats": RAW_FORMATS}
    assert _analyze_with(monkeypatch, info).platform == "SomeTube"
