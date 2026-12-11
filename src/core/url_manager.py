"""URL validation, sanitization and platform detection."""
from __future__ import annotations
import ipaddress
import re
import socket
import threading
from urllib.parse import urlparse


class URLValidationError(ValueError):
    """Raised when an URL is invalid or violates security constraints."""
    pass


class URLManager:
    """Handles verification, security filtering, and platform identification of URLs."""

    # Pre-compiled regex patterns for recognizable platforms
    PLATFORM_PATTERNS = [
        (r"(?:https?:\/\/)?(?:www\.)?(?:youtube\.com|youtu\.be)", "YouTube"),
        (r"(?:https?:\/\/)?(?:www\.)?vimeo\.com", "Vimeo"),
        (r"(?:https?:\/\/)?(?:www\.)?(?:twitter\.com|x\.com)", "X (Twitter)"),
        (r"(?:https?:\/\/)?(?:www\.)?instagram\.com", "Instagram"),
        (r"(?:https?:\/\/)?(?:www\.)?tiktok\.com", "TikTok"),
        (r"(?:https?:\/\/)?(?:www\.)?facebook\.com|fb\.watch", "Facebook"),
        (r"(?:https?:\/\/)?(?:www\.)?twitch\.tv", "Twitch"),
        (r"(?:https?:\/\/)?(?:www\.)?dailymotion\.com|dai\.ly", "Dailymotion"),
        (r"(?:https?:\/\/)?(?:www\.)?reddit\.com", "Reddit"),
        (r"(?:https?:\/\/)?(?:www\.)?soundcloud\.com", "SoundCloud"),
    ]

    MAX_URL_LENGTH = 2048

    @classmethod
    def validate_url(cls, url: str) -> str:
        """Validates that the URL is syntactically sound and not targeting local/private networks.
        
        Returns the stripped URL string if valid.
        Raises URLValidationError on failure.
        """
        if not url or not isinstance(url, str):
            raise URLValidationError("L'URL fornito è vuoto o non valido.")

        cleaned = url.strip()

        if len(cleaned) > cls.MAX_URL_LENGTH:
            raise URLValidationError(f"L'URL supera la lunghezza massima consentita ({cls.MAX_URL_LENGTH} caratteri).")

        parsed = urlparse(cleaned)

        if parsed.scheme.lower() not in ("http", "https"):
            raise URLValidationError("Il protocollo deve essere HTTP o HTTPS.")

        hostname = parsed.hostname
        if not hostname:
            raise URLValidationError("L'URL non contiene un nome di dominio valido.")

        # Check for localhost / loopback / private IP (Security specification 7.1)
        if hostname.lower() in ("localhost", "127.0.0.1", "::1", "0.0.0.0"):
            raise URLValidationError("Gli indirizzi locali (localhost / loopback) non sono consentiti.")

        ip = cls._parse_ip(hostname)
        if ip is None and cls._looks_like_numeric_host(hostname):
            # decimal / octal / hex forms such as 2130706433 or 0x7f.1 are how 127.0.0.1 hides
            raise URLValidationError("Formato di indirizzo IP non standard: usa il nome del sito o un IP nella forma 1.2.3.4.")

        if ip is not None:
            cls._check_ip(ip)
        else:
            for resolved in cls._resolve(hostname):
                if not resolved.is_global:
                    raise URLValidationError("Il nome di dominio punta a una rete privata o locale: accesso non consentito.")

        return cleaned

    @staticmethod
    def _parse_ip(hostname: str):
        try:
            ip = ipaddress.ip_address(hostname)
        except ValueError:
            return None
        if ip.version == 6 and ip.ipv4_mapped is not None:
            return ip.ipv4_mapped  # ::ffff:127.0.0.1 is just 127.0.0.1
        return ip

    @staticmethod
    def _check_ip(ip) -> None:
        if ip.is_loopback or ip.is_unspecified:
            raise URLValidationError("Gli indirizzi locali (localhost / loopback) non sono consentiti.")
        if not ip.is_global:
            raise URLValidationError("L'accesso a reti private o riservate non è consentito.")

    _NUMERIC_HOST = re.compile(r"^(0x[0-9a-f]+|\d+)(\.(0x[0-9a-f]+|\d+)){0,3}$", re.IGNORECASE)

    @classmethod
    def _looks_like_numeric_host(cls, hostname: str) -> bool:
        return bool(cls._NUMERIC_HOST.match(hostname))

    # Injectable for tests (no network); the real one is socket.getaddrinfo
    _getaddrinfo = staticmethod(socket.getaddrinfo)
    RESOLVE_TIMEOUT = 3.0

    @classmethod
    def _resolve(cls, hostname: str) -> list:
        """IP addresses a name resolves to. A failed or slow lookup returns [] and the download engine reports it.

        Redirects are not followed here: a public URL that redirects to a private address is not detected
        (accepted risk for a single-user desktop app, see docs/specifica.md section 7.1).
        """
        found: list = []

        def lookup() -> None:
            try:
                for info in cls._getaddrinfo(hostname, None):
                    ip = cls._parse_ip(info[4][0].split("%")[0])
                    if ip is not None:
                        found.append(ip)
            except (OSError, UnicodeError):
                pass

        worker = threading.Thread(target=lookup, daemon=True)
        worker.start()
        worker.join(cls.RESOLVE_TIMEOUT)
        return list(found) if not worker.is_alive() else []

    @classmethod
    def detect_platform(cls, url: str) -> str:
        """Identifies known platforms from URL, or returns 'Web / Generico'."""
        host = (urlparse(url if "//" in url else "//" + url).hostname or "").lower()
        if host == "zoom.us" or host.endswith(".zoom.us"):
            return "Zoom"
        for pattern, platform_name in cls.PLATFORM_PATTERNS:
            if re.search(pattern, url, re.IGNORECASE):
                return platform_name
        return "Web / Generico"
