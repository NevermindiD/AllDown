"""Human-readable sizes and durations, used across models, processor and UI."""
from __future__ import annotations


def format_size(size: float) -> str:
    """12345678 -> '11.8 MB'."""
    value = float(size)
    for unit in ("B", "KB", "MB", "GB"):
        if value < 1024.0:
            return f"{value:.1f} {unit}"
        value /= 1024.0
    return f"{value:.1f} TB"


def format_duration(seconds: float | int | None) -> str:
    """75 -> '01:15', 3725 -> '01:02:05'."""
    if seconds is None:
        return "--:--"
    try:
        val = float(seconds)
        if val < 0 or val != val:  # negative or NaN
            return "--:--"
        total = int(val)
    except (ValueError, TypeError, OverflowError):
        return "--:--"
    hours, rest = divmod(total, 3600)
    minutes, secs = divmod(rest, 60)
    if hours > 0:
        return f"{hours:02d}:{minutes:02d}:{secs:02d}"
    return f"{minutes:02d}:{secs:02d}"
