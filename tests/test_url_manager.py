import pytest
from src.core.url_manager import URLManager, URLValidationError


def test_url_manager_valid_urls():
    assert URLManager.validate_url("https://www.youtube.com/watch?v=dQw4w9WgXcQ") == "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
    assert URLManager.validate_url("http://vimeo.com/1234567") == "http://vimeo.com/1234567"


def test_url_manager_rejects_empty_or_non_http():
    with pytest.raises(URLValidationError):
        URLManager.validate_url("")

    with pytest.raises(URLValidationError):
        URLManager.validate_url("ftp://example.com/video.mp4")

    with pytest.raises(URLValidationError):
        URLManager.validate_url("file:///C:/video.mp4")


def test_url_manager_rejects_localhost_and_private_ips():
    with pytest.raises(URLValidationError, match="Gli indirizzi locali"):
        URLManager.validate_url("http://localhost/video")

    with pytest.raises(URLValidationError, match="Gli indirizzi locali"):
        URLManager.validate_url("http://127.0.0.1:8000/video")

    with pytest.raises(URLValidationError, match="reti private"):
        URLManager.validate_url("http://192.168.1.100/video")


def test_url_manager_platform_detection():
    assert URLManager.detect_platform("https://www.youtube.com/watch?v=123") == "YouTube"
    assert URLManager.detect_platform("https://youtu.be/123") == "YouTube"
    assert URLManager.detect_platform("https://vimeo.com/123") == "Vimeo"
    assert URLManager.detect_platform("https://twitter.com/user/status/123") == "X (Twitter)"
    assert URLManager.detect_platform("https://x.com/user/status/123") == "X (Twitter)"
    assert URLManager.detect_platform("https://www.tiktok.com/@user/video/123") == "TikTok"
    assert URLManager.detect_platform("https://example.com/some-clip") == "Web / Generico"


from src.core.url_manager import URLManager


def fake_dns(monkeypatch, *addresses):
    monkeypatch.setattr(URLManager, "_getaddrinfo",
                        staticmethod(lambda host, port: [(2, 1, 6, "", (a, 0)) for a in addresses]))


@pytest.mark.parametrize("url", [
    "http://2130706433/",          # 127.0.0.1 as a decimal number
    "http://0x7f.0.0.1/",          # hex
    "http://0177.0.0.1/",          # octal
    "http://127.1/",               # short form
    "http://[::1]/",
    "http://[::ffff:127.0.0.1]/",
    "http://0.0.0.0/",
    "http://169.254.169.254/latest/meta-data",  # cloud metadata
    "http://100.64.0.1/",          # carrier-grade NAT
    "http://10.0.0.5/",
])
def test_hidden_or_private_ip_forms_are_rejected(url):
    with pytest.raises(URLValidationError):
        URLManager.validate_url(url)


def test_name_resolving_to_a_private_address_is_rejected(monkeypatch):
    fake_dns(monkeypatch, "192.168.1.1")
    with pytest.raises(URLValidationError, match="rete privata"):
        URLManager.validate_url("https://router.example/video")


def test_name_resolving_to_public_and_private_is_rejected(monkeypatch):
    fake_dns(monkeypatch, "93.184.216.34", "10.0.0.7")
    with pytest.raises(URLValidationError):
        URLManager.validate_url("https://rebind.example/video")


def test_name_resolving_to_public_address_is_accepted(monkeypatch):
    fake_dns(monkeypatch, "93.184.216.34")
    assert URLManager.validate_url("https://example.com/v") == "https://example.com/v"


def test_unresolvable_name_is_left_to_the_download_engine(monkeypatch):
    def boom(host, port):
        raise OSError("Name or service not known")

    monkeypatch.setattr(URLManager, "_getaddrinfo", staticmethod(boom))
    assert URLManager.validate_url("https://no-such-host.invalid/v")


def test_slow_dns_does_not_hang_validation(monkeypatch):
    import time

    monkeypatch.setattr(URLManager, "RESOLVE_TIMEOUT", 0.2)
    monkeypatch.setattr(URLManager, "_getaddrinfo", staticmethod(lambda h, p: time.sleep(2) or []))
    start = time.monotonic()
    assert URLManager.validate_url("https://slow.example/v")
    assert time.monotonic() - start < 1.5


@pytest.mark.parametrize("url,expected", [
    ("https://us02web.zoom.us/rec/share/abc", True),
    ("https://zoom.us/j/123", True),
    ("https://evilzoom.us/x", False),
    ("https://example.com/?u=zoom.us", False),
])
def test_zoom_detection_is_anchored(url, expected):
    assert (URLManager.detect_platform(url) == "Zoom") == expected
