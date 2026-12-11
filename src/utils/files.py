"""Small file-system helpers shared by download and conversion."""
from __future__ import annotations
import logging
import os
import re
import shutil
import time
from typing import Optional

logger = logging.getLogger(__name__)

# Windows keeps a file locked for a moment after the process that wrote it (FFmpeg, yt-dlp) or the antivirus
# that is scanning it lets go: removing or moving it right away fails with PermissionError.
LOCK_RETRIES = 5
LOCK_RETRY_DELAY = 0.3  # seconds


def remove_file(path: str, retries: int = LOCK_RETRIES, delay: float = LOCK_RETRY_DELAY) -> bool:
    """Deletes a file, retrying while it is locked. True if it is gone; a final failure is logged, not raised."""
    for attempt in range(retries):
        try:
            os.remove(path)
            return True
        except FileNotFoundError:
            return True
        except PermissionError as ex:
            if attempt == retries - 1:
                logger.warning(f"Impossibile rimuovere {path}: {ex}")
                return False
            time.sleep(delay)
        except OSError as ex:
            logger.warning(f"Impossibile rimuovere {path}: {ex}")
            return False
    return False


def move_file(src: str, dst: str, retries: int = LOCK_RETRIES, delay: float = LOCK_RETRY_DELAY) -> None:
    """shutil.move, retrying while the source is locked. Raises the last OSError if it never succeeds."""
    for attempt in range(retries):
        try:
            shutil.move(src, dst)
            return
        except PermissionError:
            if attempt == retries - 1:
                raise
            time.sleep(delay)


# Room left in a Windows path (MAX_PATH = 260) for the folder, the " [id] (n)" part and yt-dlp's
# temporary names such as ".f137.mp4.part"
_WINDOWS_MAX_PATH = 260
_NAME_RESERVE = 60
MAX_TITLE_BYTES = 200


def title_budget(directory: str, windows: Optional[bool] = None) -> int:
    """How many bytes of the video title fit in a file name inside `directory`.

    On Windows the whole path must stay under 260 characters (long paths are off by default), otherwise
    yt-dlp fails with "No such file or directory" on long titles. Never less than 32.
    """
    if windows is None:
        windows = os.name == "nt"
    if not windows:
        return MAX_TITLE_BYTES
    room = _WINDOWS_MAX_PATH - len(os.path.abspath(directory)) - _NAME_RESERVE
    return max(32, min(MAX_TITLE_BYTES, room))


def free_path(path: str) -> str:
    """Returns `path` if unused, otherwise `name (1).ext`, `name (2).ext`, ... (first free one)."""
    if not os.path.exists(path):
        return path
    base, ext = os.path.splitext(path)
    n = 1
    while os.path.exists(f"{base} ({n}){ext}"):
        n += 1
    return f"{base} ({n}){ext}"


def _id_pattern(video_id: str) -> "re.Pattern[str]":
    """Matches '<anything> [<id>].<ext>' and '<anything> [<id>] (n).<ext>' (the downloader's naming scheme)."""
    return re.compile(r"\[" + re.escape(video_id) + r"\]( \((\d+)\))?\.([A-Za-z0-9]+)$")


def find_existing_media(directory: str, video_id: str, ext: str) -> Optional[str]:
    """Path of an already downloaded file for this video id with this extension, or None.

    Matching on the id (not the title) survives the downloader's title sanitizing and truncation.
    Temporary files (.part, .f137.mp4, ...) never match.
    """
    if not video_id or not os.path.isdir(directory):
        return None
    pattern = _id_pattern(video_id)
    for name in sorted(os.listdir(directory)):
        m = pattern.search(name)
        if m and m.group(3).lower() == ext.lower().lstrip("."):
            return os.path.join(directory, name)
    return None


def next_name_suffix(directory: str, video_id: str) -> str:
    """' (1)', ' (2)', ... — the first suffix not used yet by a file of this video id; '' if nothing exists."""
    if not video_id or not os.path.isdir(directory):
        return ""
    pattern = _id_pattern(video_id)
    used = set()
    found = False
    for name in os.listdir(directory):
        m = pattern.search(name)
        if m:
            found = True
            used.add(int(m.group(2)) if m.group(2) else 0)
    if not found:
        return ""
    n = 1
    while n in used:
        n += 1
    return f" ({n})"
