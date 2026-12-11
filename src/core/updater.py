"""Updates yt-dlp (the download engine), which breaks whenever a site changes: keeping it fresh is routine."""
from __future__ import annotations
import sys
from dataclasses import dataclass
from typing import Callable, List

from src.core.proc import run_silent

PIP_TIMEOUT = 300  # seconds
_READ_VERSION = "import importlib.metadata as m; print(m.version('yt-dlp'))"


@dataclass
class UpdateResult:
    ok: bool
    old_version: str
    new_version: str
    message: str

    @property
    def changed(self) -> bool:
        return self.ok and self.new_version != self.old_version


def is_frozen() -> bool:
    """True when running from a packaged executable: pip cannot update that, a new build is needed."""
    return bool(getattr(sys, "frozen", False))


def installed_version(run: Callable = run_silent) -> str:
    """Version of yt-dlp as installed on disk right now (a fresh process, so it sees an update just made)."""
    res = run([sys.executable, "-c", _READ_VERSION], timeout=30)
    return res.stdout.strip() if res.returncode == 0 else "sconosciuta"


def running_version() -> str:
    """Version of yt-dlp loaded in this process."""
    try:
        from yt_dlp.version import __version__
        return __version__
    except Exception:
        return "sconosciuta"


def update_ytdlp(run: Callable = run_silent) -> UpdateResult:
    """Runs `pip install --upgrade yt-dlp` in the current environment. Never raises."""
    old = installed_version(run)
    cmd: List[str] = [sys.executable, "-m", "pip", "install", "--upgrade", "yt-dlp"]
    try:
        res = run(cmd, timeout=PIP_TIMEOUT)
    except Exception as ex:
        return UpdateResult(False, old, old, f"Aggiornamento non riuscito: {ex}")
    if res.returncode != 0:
        tail = (res.stderr or res.stdout or "").strip().splitlines()[-3:]
        return UpdateResult(False, old, old, "Aggiornamento non riuscito: " + " ".join(tail))
    new = installed_version(run)
    return UpdateResult(True, old, new, "")
