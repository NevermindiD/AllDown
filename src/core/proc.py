"""Single place for launching external programs (FFmpeg, Defender): UTF-8 decoding and no console window on Windows."""
from __future__ import annotations
import os
import subprocess
from typing import Any, List


def silent_kwargs() -> dict:
    """subprocess kwargs that stop a console window from flashing on Windows, plus an empty stdin.

    Under pythonw.exe (how avvia.bat starts the app) there is no console: an inherited stdin would be invalid,
    and FFmpeg must never wait for keyboard input anyway.
    """
    kwargs: dict = {"stdin": subprocess.DEVNULL}
    if os.name == "nt":
        kwargs["creationflags"] = getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
        si = subprocess.STARTUPINFO()
        si.dwFlags |= subprocess.STARTF_USESHOWWINDOW
        si.wShowWindow = subprocess.SW_HIDE
        kwargs["startupinfo"] = si
    return kwargs


def run_silent(cmd: List[str], timeout: float | None = None, **kwargs: Any) -> subprocess.CompletedProcess:
    """Runs a command capturing stdout/stderr as text. Never raises on a non-zero exit code.

    Output is decoded as UTF-8 with replacement: FFmpeg prints UTF-8 even when the Windows code page is not,
    so undecodable bytes must not abort the call.
    """
    return subprocess.run(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        encoding="utf-8",
        errors="replace",
        check=False,
        timeout=timeout,
        **silent_kwargs(),
        **kwargs,
    )


def popen_silent(cmd: List[str], **kwargs: Any) -> subprocess.Popen:
    """Starts a command with piped, UTF-8 decoded stdout/stderr (same rules as run_silent)."""
    return subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        encoding="utf-8",
        errors="replace",
        **silent_kwargs(),
        **kwargs,
    )


def silence_ytdlp_subprocesses() -> None:
    """Windows only: makes the processes yt-dlp starts (FFmpeg) run without a console window.

    This patches yt_dlp.utils.Popen globally; it is applied once at import of this module and is the only
    monkey-patch in the code base. It is skipped silently if yt-dlp changes its internals.
    """
    if os.name != "nt":
        return
    try:
        import yt_dlp.utils as yt_utils

        original_init = yt_utils.Popen.__init__

        def silent_init(self, args, *remaining, **kwargs):
            kwargs["creationflags"] = kwargs.get("creationflags", 0) | getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)
            return original_init(self, args, *remaining, **kwargs)

        yt_utils.Popen.__init__ = silent_init
    except Exception:  # internals changed: a flashing console window is cosmetic, not fatal
        pass


silence_ytdlp_subprocesses()
