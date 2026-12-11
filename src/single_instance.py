"""Single-instance guard based on QLockFile."""
from PySide6.QtCore import QLockFile


def acquire_single_instance_lock(path: str) -> QLockFile | None:
    """Return the held lock, or None if another live instance owns it."""
    lock = QLockFile(path)
    if lock.tryLock(100):
        return lock
    # A lock left by a crashed process is stale: remove it and retry once.
    if lock.removeStaleLockFile() and lock.tryLock(100):
        return lock
    return None
