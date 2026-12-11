import os

import pytest

from src.storage.settings_manager import SettingsManager
from src.ui.converter_widget import ConverterWidget
from src.ui.main_window import MainWindow


def test_settings_roundtrip_and_defaults(tmp_path):
    s = SettingsManager(str(tmp_path / "s.db"))
    assert s.get("missing") is None and s.get("missing", 5) == 5
    s.set("a", "è/ñ")
    s.set("b", None)
    s.set("c", {"x": [1, 2]})
    s.set("a", "changed")
    again = SettingsManager(str(tmp_path / "s.db"))
    assert again.get("a") == "changed" and again.get("b") is None and again.get("c") == {"x": [1, 2]}


def test_unreadable_value_gives_default(tmp_path):
    s = SettingsManager(str(tmp_path / "s.db"))
    import sqlite3
    conn = sqlite3.connect(s.db_path)
    conn.execute("INSERT INTO settings VALUES ('bad', '{not json')")
    conn.commit()
    conn.close()
    assert s.get("bad", "fallback") == "fallback"


def test_download_panel_restores_folder_and_browser(qapp, history, settings, tmp_path):
    from src.ui.download_widget import DownloadWidget

    folder = tmp_path / "my videos"
    folder.mkdir()
    settings.set("download_dir", str(folder))
    settings.set("remember_browser", True)
    settings.set("browser", "firefox")
    dw = DownloadWidget(history_manager=history, settings=settings)
    assert dw.dest_input.text() == str(folder)
    assert dw.browser_combo.currentData() == "firefox"


def test_missing_saved_folder_falls_back_to_default(qapp, history, settings, tmp_path):
    from src.ui.download_widget import DownloadWidget

    settings.set("download_dir", str(tmp_path / "gone"))
    dw = DownloadWidget(history_manager=history, settings=settings)
    assert dw.dest_input.text() == dw.default_download_dir


def test_user_choices_are_saved_by_the_download_panel(qapp, history, settings):
    from src.ui.download_widget import DownloadWidget

    dw = DownloadWidget(history_manager=history, settings=settings)
    dw.btn_remember_browser.setChecked(True)
    dw.browser_combo.setCurrentIndex(dw.browser_combo.findData("brave"))
    dw.browser_combo.activated.emit(dw.browser_combo.currentIndex())
    assert settings.get("browser") == "brave"


def test_converter_restores_mode_format_and_quality(qapp, history, settings, tmp_path):
    settings.set("converter_mode", "video")
    settings.set("converter_format_video", "webm")
    settings.set("converter_video_quality", "high")
    settings.set("converter_audio_bitrate", "256k")
    cw = ConverterWidget(history_manager=history, settings=settings)
    assert cw.radio_video.isChecked()
    assert cw.target_format_combo.currentData() == "webm"
    assert cw.video_quality_combo.currentData() == "high"
    assert cw.bitrate_combo.currentData() == "256k"


def test_converter_format_is_remembered_per_mode(qapp, history, settings):
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.target_format_combo.setCurrentIndex(cw.target_format_combo.findData("flac"))
    cw.target_format_combo.activated.emit(cw.target_format_combo.currentIndex())
    cw.radio_video.click()
    assert settings.get("converter_mode") == "video"
    cw.target_format_combo.setCurrentIndex(cw.target_format_combo.findData("mkv"))
    cw.target_format_combo.activated.emit(cw.target_format_combo.currentIndex())
    cw.radio_audio.click()
    assert cw.target_format_combo.currentData() == "flac"  # the audio choice came back
    cw.radio_video.click()
    assert cw.target_format_combo.currentData() == "mkv"


def test_restoring_does_not_write_settings(qapp, history, settings):
    settings.set("converter_mode", "video")
    ConverterWidget(history_manager=history, settings=settings)
    assert settings.get("converter_format_video") is None and settings.get("converter_format_audio") is None


def test_converter_folder_is_saved_when_valid(qapp, history, settings, tmp_path):
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.dest_folder_input.setText(str(tmp_path))
    cw.dest_folder_input.editingFinished.emit()
    assert settings.get("converter_dir") == str(tmp_path)
    cw.dest_folder_input.setText(str(tmp_path / "does not exist"))
    cw.dest_folder_input.editingFinished.emit()
    assert settings.get("converter_dir") == str(tmp_path)  # invalid path not stored


def test_main_window_shares_one_settings_manager(qapp):
    w = MainWindow()
    assert w.download_widget.settings is w.settings and w.converter_widget.settings is w.settings


def test_locked_settings_database_is_not_set_aside(tmp_path, monkeypatch, caplog):
    import sqlite3
    db = tmp_path / "settings.db"
    SettingsManager(str(db)).set("k", 1)

    def locked(self):
        raise sqlite3.OperationalError("database is locked")

    monkeypatch.setattr(SettingsManager, "_create_table", locked)
    s = SettingsManager(str(db))
    assert s.recovered_backup is None and "locked" in s.unavailable
    assert "non utilizzabile" in caplog.text and os.listdir(tmp_path) == ["settings.db"]
    monkeypatch.undo()
    assert SettingsManager(str(db)).get("k") == 1
