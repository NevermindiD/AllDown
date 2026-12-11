from src.models.video_info import DownloadProgress, VideoFormat, VideoMetadata
from src.utils.formatting import format_duration, format_size


def test_format_size():
    assert format_size(0) == "0.0 B"
    assert format_size(1536) == "1.5 KB"
    assert format_size(5 * 1024 ** 3) == "5.0 GB"
    assert format_size(3 * 1024 ** 4) == "3.0 TB"


def test_format_duration():
    assert format_duration(75) == "01:15"
    assert format_duration(3725.9) == "01:02:05"
    assert format_duration(0) == "00:00"
    assert format_duration(12.3) == "00:12"
    assert format_duration(12.7) == "00:12"
    assert format_duration(None) == "--:--"
    assert format_duration(-5) == "--:--"
    assert format_duration(float("nan")) == "--:--"
    assert format_duration(float("inf")) == "--:--"


def test_models_use_the_shared_formatters():
    assert VideoFormat("1", "mp4", filesize=2048).filesize_formatted == "2.0 KB"
    assert VideoFormat("1", "mp4").filesize_formatted == "~dimensione non nota"
    assert VideoMetadata("id", "t", "u", "p", duration_seconds=3725).duration_formatted == "01:02:05"
    assert VideoMetadata("id", "t", "u", "p").duration_formatted == "Durata sconosciuta"
    assert DownloadProgress(speed_bytes_sec=1536).speed_formatted == "1.5 KB/s"
    assert DownloadProgress().speed_formatted == "-- KB/s"
    # ETA formatting with float, int, None, negative (preventing ValueError: Unknown format code 'd' for object of type 'float')
    assert DownloadProgress(eta_seconds=12.4).eta_formatted == "00:12"
    assert DownloadProgress(eta_seconds=75.8).eta_formatted == "01:15"
    assert DownloadProgress(eta_seconds=3661).eta_formatted == "01:01:01"
    assert DownloadProgress(eta_seconds=None).eta_formatted == "--:--"
    assert DownloadProgress(eta_seconds=-1).eta_formatted == "--:--"
