"""Hides secrets carried in link query parameters (e.g. Zoom ?pwd=...) before they are stored or logged."""
from __future__ import annotations
import re

_SECRET_PARAM = re.compile(
    r"(?i)([?&])(pwd|password|passwd|token|access_token|auth|key|sig|signature|secret|session)=([^&#\s'\"<>]*)"
)
_URL = re.compile(r"https?://[^\s'\"<>]+", re.IGNORECASE)


def redact_url(url: str) -> str:
    """Replaces the value of secret query parameters with ***; everything else is left untouched."""
    return _SECRET_PARAM.sub(r"\1\2=***", url) if "=" in url and "?" in url else url


def redact_text(text: str) -> str:
    """Applies redact_url to every http(s) URL found in free text."""
    return _URL.sub(lambda m: redact_url(m.group(0)), text)
