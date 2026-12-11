import pytest

from src.core.errors import translate_error


@pytest.mark.parametrize("raw, expected", [
    ("ERROR: [youtube] x: Private video. Sign in", "privato"),
    ("ERROR: Failed to decrypt with DPAPI", "blocco di sicurezza"),
    ("Instagram sent an empty media response", "Instagram richiede l'accesso"),
    ("ERROR: [twitter] 123: No video could be found in this tweet", "Nessun video trovato"),
    ("could not find chrome cookies database", "Nessun database di cookie"),
    ("sqlite3.OperationalError: database is locked", "bloccato dal browser"),
    ("ERROR: Sign in to confirm your age", "verifica dell'età"),
    ("Sign in to confirm you're not a bot", "anti-bot"),
    ("ERROR: Video unavailable", "non è più disponibile"),
    ("This video is not available in your country", "restrizioni geografiche"),
    ("ERROR: DRM protected", "DRM"),
    ("Unsupported URL: https://x", "non è supportato"),
    ("HTTP Error 403: Forbidden", "403"),
    ("HTTP Error 404: Not Found", "404"),
    ("HTTP Error 429: Too Many Requests", "429"),
    ("The read operation timed out", "Timeout"),
    ("[Errno -2] Name or service not known", "risolvere il nome"),
    ("OSError: [Errno 28] No space left on device", "Spazio su disco"),
])
def test_known_errors_get_friendly_messages(raw, expected):
    assert expected in translate_error(raw)


def test_unknown_error_is_cleaned_not_hidden():
    msg = translate_error("ERROR: something odd happened; please report this issue on github")
    assert msg == "Errore: something odd happened"


from src.core.errors import is_network_error


@pytest.mark.parametrize("msg", [
    "The read operation timed out", "Connection reset by peer", "HTTP Error 503: Service Unavailable",
    "[Errno -3] Temporary failure in name resolution", "IncompleteRead(1000 bytes read)", "Unable to download webpage",
])
def test_network_errors_are_recognized(msg):
    assert is_network_error(msg)


@pytest.mark.parametrize("msg", [
    "ERROR: Video unavailable", "HTTP Error 403: Forbidden", "HTTP Error 404: Not Found", "Private video",
    "No space left on device", "Unsupported URL: https://x", "boom",
    "Unable to download webpage: HTTP Error 404: Not Found", "unable to download video data: HTTP Error 403: Forbidden",
])
def test_permanent_errors_are_not_network_errors(msg):
    assert not is_network_error(msg)
