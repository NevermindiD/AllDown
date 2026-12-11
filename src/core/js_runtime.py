"""Detects a JavaScript runtime for yt-dlp (needed to solve YouTube challenges)."""
from __future__ import annotations
import shutil
from typing import Dict, Optional, Tuple

# Preference order; names are the keys yt-dlp accepts for its `js_runtimes` option
SUPPORTED_RUNTIMES = ("deno", "node", "bun", "quickjs")


def detect_js_runtime() -> Optional[Tuple[str, str]]:
    """Returns (name, path) of the first available runtime, or None."""
    for name in SUPPORTED_RUNTIMES:
        path = shutil.which(name)
        if path:
            return name, path
    return None


def ydl_js_options() -> Dict[str, dict]:
    """yt-dlp options that enable the detected runtime (empty dict when none is installed)."""
    found = detect_js_runtime()
    if not found:
        return {}
    name, path = found
    return {"js_runtimes": {name: {"path": path}}}
