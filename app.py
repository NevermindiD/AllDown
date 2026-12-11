"""Universal Video Downloader - Application Entrypoint."""
import sys
import os

# Ensure project root is in sys.path
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
if BASE_DIR not in sys.path:
    sys.path.insert(0, BASE_DIR)

from PySide6.QtWidgets import QApplication, QMessageBox
from PySide6.QtCore import Qt
from src.config import data_dir
from src.single_instance import acquire_single_instance_lock
from src.logging_setup import install_excepthooks, setup_logging
from src.ui.main_window import MainWindow


def main():
    # Enable high-DPI scaling on Windows
    QApplication.setHighDpiScaleFactorRoundingPolicy(
        Qt.HighDpiScaleFactorRoundingPolicy.PassThrough
    )

    app = QApplication(sys.argv)
    app.setApplicationName("Universal Video Downloader")
    app.setOrganizationName("UniversalVideoDownloader")

    log_path = setup_logging()
    app._error_bridge = install_excepthooks(log_path)  # keep a reference: the bridge must outlive main()

    lock = acquire_single_instance_lock(os.path.join(data_dir(), "app.lock"))
    if lock is None:
        QMessageBox.information(None, "Universal Video Downloader", "Universal Video Downloader è già aperto.")
        sys.exit(0)

    window = MainWindow()
    window.show()

    code = app.exec()
    lock.unlock()
    sys.exit(code)


if __name__ == "__main__":
    main()
