"""Opens files and folders with the system's default application, on any platform."""
from __future__ import annotations
import os

from PySide6.QtCore import QUrl
from PySide6.QtGui import QDesktopServices


def open_path(path: str) -> bool:
    """Opens a file or folder with the default application. Returns False if the path does not exist."""
    if not path or not os.path.exists(path):
        return False
    return QDesktopServices.openUrl(QUrl.fromLocalFile(os.path.abspath(path)))


def reveal_in_folder(path: str) -> bool:
    """Opens the folder that contains `path` (or `path` itself when it is a folder)."""
    if not path:
        return False
    folder = path if os.path.isdir(path) else os.path.dirname(os.path.abspath(path))
    return open_path(folder)
