import os

from src import config
from src.storage.history_manager import HistoryManager


def test_env_override_controls_every_folder(tmp_path):
    base = os.environ["UVD_DATA_DIR"]
    assert config.data_dir() == base
    assert config.log_dir().startswith(base) and os.path.isdir(config.log_dir())
    assert config.quarantine_dir().startswith(base)
    assert config.default_download_dir().startswith(base)
    assert config.history_db_path().startswith(base)


def test_default_history_manager_uses_the_data_dir():
    hm = HistoryManager()
    assert hm.db_path == config.history_db_path()
    assert os.path.isfile(hm.db_path)


def test_legacy_history_is_copied_once(tmp_path):
    legacy = tmp_path / "old" / "history.db"
    legacy.parent.mkdir()
    legacy.write_bytes(b"legacy data")
    new = tmp_path / "new.db"
    assert config.migrate_legacy_history(str(legacy), str(new)) is True
    assert new.read_bytes() == b"legacy data"
    new.write_bytes(b"newer")
    assert config.migrate_legacy_history(str(legacy), str(new)) is False  # never overwrites
    assert new.read_bytes() == b"newer"


def test_migration_without_legacy_file_does_nothing(tmp_path):
    assert config.migrate_legacy_history(str(tmp_path / "missing.db"), str(tmp_path / "new.db")) is False


def test_widgets_use_the_download_dir_from_config(qapp):
    from src.ui.main_window import MainWindow

    w = MainWindow()
    assert w.download_widget.default_download_dir == config.default_download_dir()
    assert w.converter_widget.default_dir == config.default_download_dir()


def test_legacy_file_is_renamed_after_copy_and_not_copied_again(tmp_path):
    legacy = tmp_path / "history.db"
    legacy.write_bytes(b"legacy")
    new = tmp_path / "new.db"
    assert config.migrate_legacy_history(str(legacy), str(new)) is True
    assert not legacy.exists() and (tmp_path / "history.db.migrated").exists()
    new.unlink()
    assert config.migrate_legacy_history(str(legacy), str(new)) is False
