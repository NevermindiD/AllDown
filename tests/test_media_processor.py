from src.core.media_processor import MediaProcessor


def test_media_processor_finds_ffmpeg():
    # Since we installed imageio-ffmpeg in the virtual environment, this should succeed!
    path = MediaProcessor.get_ffmpeg_path()
    assert path is not None
    assert MediaProcessor.is_ffmpeg_available() is True
