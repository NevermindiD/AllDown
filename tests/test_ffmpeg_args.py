import pytest

from src.core.media_processor import AUDIO_FORMATS, VIDEO_FORMATS, build_ffmpeg_args


def val(args, flag):
    return args[args.index(flag) + 1]


@pytest.mark.parametrize("fmt", ["mp3", "aac", "m4a", "ogg", "opus"])
def test_lossy_audio_uses_the_chosen_bitrate(fmt):
    assert val(build_ffmpeg_args(fmt, "256k"), "-b:a") == "256k"
    assert "-vn" in build_ffmpeg_args(fmt, "256k")


@pytest.mark.parametrize("fmt", ["wav", "flac"])
def test_lossless_audio_has_no_bitrate(fmt):
    assert "-b:a" not in build_ffmpeg_args(fmt, "256k")


def test_webm_quality_and_bitrate_are_honoured():
    high = build_ffmpeg_args("webm", "128k", "high")
    low = build_ffmpeg_args("webm", "128k", "low")
    assert int(val(high, "-crf")) < int(val(low, "-crf"))
    assert val(high, "-b:a") == "128k"


@pytest.mark.parametrize("fmt", ["mp4", "mkv", "mov"])
def test_h264_containers_use_quality_crf(fmt):
    assert val(build_ffmpeg_args(fmt, "192k", "high"), "-crf") == "18"
    assert val(build_ffmpeg_args(fmt, "192k", "low"), "-crf") == "28"


def test_mp4_is_faststart_and_gif_has_no_audio():
    assert "+faststart" in build_ffmpeg_args("mp4")
    gif = build_ffmpeg_args("gif")
    assert "-an" in gif and "-vf" in gif


def test_every_offered_format_builds_without_error():
    for fmt in AUDIO_FORMATS + VIDEO_FORMATS:
        assert build_ffmpeg_args(fmt)


def test_widget_offers_only_supported_audio_formats(qapp, history, settings):
    from src.ui.converter_widget import ConverterWidget

    cw = ConverterWidget(history_manager=history, settings=settings)
    offered = {cw.target_format_combo.itemData(i) for i in range(cw.target_format_combo.count())}
    assert offered <= set(AUDIO_FORMATS)
    cw.radio_video.setChecked(True)
    offered = {cw.target_format_combo.itemData(i) for i in range(cw.target_format_combo.count())}
    assert offered <= set(VIDEO_FORMATS)
