import os
import tempfile
from src.storage.history_manager import HistoryManager


def test_history_lifecycle():
    with tempfile.TemporaryDirectory() as tmpdir:
        db_path = os.path.join(tmpdir, "test_history.db")
        manager = HistoryManager(db_path=db_path)

        # 1. Add entry
        entry_id = manager.add_entry(
            title="Sample Video",
            url="https://example.com/watch?v=1",
            platform="TestPlatform",
            format_id="best",
            status="in_progress"
        )
        assert entry_id > 0

        # 2. Query
        records = manager.get_history()
        assert len(records) == 1
        assert records[0]["title"] == "Sample Video"
        assert records[0]["status"] == "in_progress"

        # 3. Update status to completed
        manager.update_entry(
            entry_id=entry_id,
            status="completed",
            file_path="C:/downloads/sample.mp4",
            file_size=1024000
        )
        updated = manager.get_history()[0]
        assert updated["status"] == "completed"
        assert updated["file_size"] == 1024000
        assert updated["file_path"] == "C:/downloads/sample.mp4"

        # 4. Delete entry
        manager.delete_entry(entry_id)
        assert len(manager.get_history()) == 0


import sqlite3

from src.storage.history_manager import MIGRATIONS


def _make_v0_database(path):
    """The schema as shipped before versioning, with one real-looking row."""
    conn = sqlite3.connect(path)
    conn.execute("""
        CREATE TABLE download_history (
            id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL, platform TEXT NOT NULL,
            format_id TEXT, file_path TEXT, file_size INTEGER DEFAULT 0, status TEXT NOT NULL,
            created_at TEXT NOT NULL, error_message TEXT)
    """)
    conn.execute("INSERT INTO download_history (title, url, platform, status, created_at, file_path, file_size) "
                 "VALUES ('Old video', 'https://example.com/v', 'YouTube', 'completed', '2026-10-09 20:47:00', '/x/old.mp4', 99)")
    conn.commit()
    conn.close()


def test_old_database_is_migrated_without_losing_rows(tmp_path):
    db = str(tmp_path / "old.db")
    _make_v0_database(db)
    manager = HistoryManager(db)
    rec = manager.get_history()[0]
    assert rec["title"] == "Old video" and rec["file_size"] == 99 and rec["file_path"] == "/x/old.mp4"
    assert rec["kind"] == "download" and rec["source_path"] is None
    conn = sqlite3.connect(db)
    assert conn.execute("PRAGMA user_version").fetchone()[0] == len(MIGRATIONS)
    assert any(r[1] == "idx_history_created_at" for r in conn.execute("PRAGMA index_list(download_history)"))
    conn.close()


def test_migration_is_idempotent(tmp_path):
    db = str(tmp_path / "old.db")
    _make_v0_database(db)
    HistoryManager(db)
    again = HistoryManager(db)  # must not try to add the columns twice
    assert len(again.get_history()) == 1


def test_fresh_database_gets_the_latest_schema(tmp_path):
    manager = HistoryManager(str(tmp_path / "new.db"))
    eid = manager.add_entry("Song.mp3", "", "Convertitore", "MP4 ➜ MP3", "completed", kind="conversion", source_path="/in/a.mp4")
    rec = manager.get_history()[0]
    assert rec["id"] == eid and rec["kind"] == "conversion" and rec["source_path"] == "/in/a.mp4" and rec["url"] == ""


def test_converter_writes_conversions_with_their_kind(qapp, tmp_path, history, settings, monkeypatch):
    from src.ui.converter_widget import ConverterWidget
    from PySide6.QtWidgets import QMessageBox

    monkeypatch.setattr(QMessageBox, "exec", lambda self: 0)
    out = tmp_path / "out.mp3"
    out.write_bytes(b"x" * 10)
    cw = ConverterWidget(history_manager=history, settings=settings)
    cw.current_file_info = {"file_name": "in.mp4", "file_path": "/src/in.mp4"}
    cw._on_conversion_finished(str(out))
    rec = history.get_history()[0]
    assert rec["kind"] == "conversion" and rec["source_path"] == "/src/in.mp4" and rec["url"] == ""
    assert rec["file_path"] == str(out) and rec["status"] == "completed"


def test_orphaned_in_progress_rows_become_interrupted(tmp_path):
    manager = HistoryManager(str(tmp_path / "h.db"))
    a = manager.add_entry("A", "u", "p", status="in_progress")
    b = manager.add_entry("B", "u", "p", status="in_progress")
    c = manager.add_entry("C", "u", "p", status="completed")
    assert manager.mark_interrupted() == 2
    rows = {r["id"]: r for r in manager.get_history()}
    assert rows[a]["status"] == rows[b]["status"] == "interrupted" and "Interrotto" in rows[a]["error_message"]
    assert rows[c]["status"] == "completed"
    assert manager.mark_interrupted() == 0


def test_main_window_cleans_orphans_at_startup(qapp, tmp_path, monkeypatch):
    from src.config import history_db_path
    from src.ui.main_window import MainWindow

    seeded = HistoryManager(history_db_path())
    eid = seeded.add_entry("Stuck", "u", "p", status="in_progress")
    window = MainWindow()
    rec = next(r for r in window.history_manager.get_history() if r["id"] == eid)
    assert rec["status"] == "interrupted"


def test_history_widget_labels_interrupted_and_blocked(qapp, tmp_path):
    from src.ui.history_widget import HistoryWidget

    manager = HistoryManager(str(tmp_path / "h.db"))
    manager.add_entry("A", "u", "p", status="interrupted")
    manager.add_entry("B", "u", "p", status="blocked")
    w = HistoryWidget(manager)
    labels = {w.table.item(r, 5).text() for r in range(w.table.rowCount())}
    assert labels == {"Interrotto", "Bloccato"}


def _history_widget(tmp_path, entries):
    from src.ui.history_widget import HistoryWidget

    manager = HistoryManager(str(tmp_path / "h.db"))
    for e in entries:
        manager.add_entry(**e)
    return manager, HistoryWidget(manager)


def _row_buttons(widget, row):
    from PySide6.QtWidgets import QPushButton

    return [b.text() for b in widget.table.cellWidget(row, 6).findChildren(QPushButton)]


def test_retry_button_only_for_unfinished_downloads(qapp, tmp_path):
    manager, w = _history_widget(tmp_path, [
        dict(title="ok", url="https://x/ok", platform="p", status="completed"),
        dict(title="bad", url="https://x/bad", platform="p", status="failed"),
        dict(title="stop", url="https://x/stop", platform="p", status="cancelled"),
        dict(title="cut", url="https://x/cut", platform="p", status="interrupted"),
        dict(title="conv", url="", platform="Convertitore", status="failed", kind="conversion", source_path="/a.mp4"),
    ])
    by_title = {w.table.item(r, 2).text().split("\n")[0]: _row_buttons(w, r) for r in range(w.table.rowCount())}
    assert "↻" not in by_title["ok"]
    assert all("↻" in by_title[t] for t in ("bad", "stop", "cut"))
    assert "↻" not in by_title["conv"]


def test_retry_and_convert_buttons_emit_their_signals(qapp, tmp_path):
    media = tmp_path / "done.mp4"
    media.write_bytes(b"x")
    manager, w = _history_widget(tmp_path, [
        dict(title="bad", url="https://x/bad", platform="p", status="failed"),
    ])
    eid = manager.add_entry("done", "https://x/done", "p", status="completed")
    manager.update_entry(eid, "completed", file_path=str(media), file_size=1)
    w.load_history()
    got = []
    w.retry_requested.connect(lambda u: got.append(("retry", u)))
    w.convert_requested.connect(lambda p: got.append(("convert", p)))
    from PySide6.QtWidgets import QPushButton
    for r in range(w.table.rowCount()):
        for b in w.table.cellWidget(r, 6).findChildren(QPushButton):
            if b.text() in ("↻", "⇄"):
                b.click()
    assert ("retry", "https://x/bad") in got and ("convert", str(media)) in got


def test_main_window_retry_fills_url_and_starts_analysis(qapp, monkeypatch):
    from src.ui.main_window import MainWindow

    w = MainWindow()
    started = []
    monkeypatch.setattr(w.download_widget, "_start_analysis", lambda: started.append(w.download_widget.url_input.text()))
    w.history_widget.retry_requested.emit("https://example.com/again")
    assert started == ["https://example.com/again"]
    assert w.tabs.currentWidget() is w.download_widget


def test_main_window_convert_opens_converter_with_the_file(qapp, tmp_path, monkeypatch):
    from src.ui.main_window import MainWindow

    f = tmp_path / "a.mp3"
    f.write_bytes(b"x")
    w = MainWindow()
    loaded = []
    monkeypatch.setattr(w.converter_widget, "load_file", loaded.append)
    w.history_widget.convert_requested.emit(str(f))
    assert loaded == [str(f)] and w.tabs.currentWidget() is w.converter_widget


def test_history_is_paged(qapp, tmp_path):
    from src.ui.history_widget import HistoryWidget

    manager = HistoryManager(str(tmp_path / "h.db"))
    for i in range(HistoryWidget.PAGE_SIZE + 30):
        manager.add_entry(f"v{i}", "u", "p", status="completed")
    w = HistoryWidget(manager)
    assert w.table.rowCount() == HistoryWidget.PAGE_SIZE
    assert not w.btn_more.isHidden() and "di 130" in w.count_label.text()
    w.btn_more.click()
    assert w.table.rowCount() == 130 and w.btn_more.isHidden()


def test_garbage_file_is_set_aside_and_a_new_database_is_created(tmp_path):
    db = tmp_path / "history.db"
    db.write_bytes(b"this is not an sqlite database " * 50)
    manager = HistoryManager(str(db))
    assert manager.recovered_backup and os.path.exists(manager.recovered_backup)
    assert open(manager.recovered_backup, "rb").read().startswith(b"this is not")  # nothing destroyed
    assert manager.get_history() == []
    manager.add_entry("after", "u", "p")
    assert len(manager.get_history()) == 1


def test_healthy_database_is_not_touched(tmp_path):
    db = str(tmp_path / "h.db")
    HistoryManager(db).add_entry("a", "u", "p")
    again = HistoryManager(db)
    assert again.recovered_backup is None and len(again.get_history()) == 1


def test_truncated_database_is_recovered(tmp_path):
    db = tmp_path / "h.db"
    manager = HistoryManager(str(db))
    for i in range(300):
        manager.add_entry(f"title {i}" * 5, "https://example.com/" + "x" * 50, "p")
    data = db.read_bytes()
    db.write_bytes(data[: len(data) // 2])  # cut in the middle of the pages
    recovered = HistoryManager(str(db))
    assert recovered.recovered_backup is not None and recovered.get_history() == []


def test_settings_database_recovers_too(tmp_path):
    from src.storage.settings_manager import SettingsManager

    db = tmp_path / "s.db"
    db.write_bytes(b"garbage" * 100)
    s = SettingsManager(str(db))
    assert s.recovered_backup and s.get("x", 1) == 1
    s.set("x", 2)
    assert s.get("x") == 2


def test_main_window_warns_once_about_a_recovered_database(qapp, monkeypatch):
    from PySide6.QtWidgets import QMessageBox
    from src.config import history_db_path
    from src.ui.main_window import MainWindow

    open(history_db_path(), "wb").write(b"broken" * 100)
    shown = []
    monkeypatch.setattr(QMessageBox, "warning", staticmethod(lambda *a, **k: shown.append(a[2])))
    MainWindow()
    assert len(shown) == 1 and "corrupt" in shown[0]


def test_half_applied_migration_is_finished_and_not_set_aside(tmp_path):
    db = tmp_path / "history.db"
    HistoryManager(str(db))
    conn = sqlite3.connect(db)
    conn.execute("ALTER TABLE download_history DROP COLUMN source_path")
    conn.execute("PRAGMA user_version = 0")  # as if the first migration died after adding 'kind'
    conn.execute("INSERT INTO download_history (title,url,platform,status,created_at) VALUES ('a','u','p','completed','now')")
    conn.commit()
    conn.close()
    manager = HistoryManager(str(db))
    assert manager.recovered_backup is None and len(manager.get_history()) == 1
    assert "source_path" in manager.get_history()[0]


def test_failed_migration_rolls_back_completely(tmp_path, monkeypatch):
    db = tmp_path / "history.db"
    monkeypatch.setattr("src.storage.history_manager.MIGRATIONS", [["ALTER TABLE download_history ADD COLUMN x TEXT", "BROKEN SQL"]])
    HistoryManager(str(db))  # error is not corruption: logged, not raised
    conn = sqlite3.connect(db)
    cols = [r[1] for r in conn.execute("PRAGMA table_info(download_history)")]
    assert "x" not in cols and conn.execute("PRAGMA user_version").fetchone()[0] == 0
    conn.close()


def test_locked_database_is_not_set_aside_and_is_reported(tmp_path, monkeypatch, caplog):
    db = tmp_path / "history.db"
    HistoryManager(str(db)).add_entry("keep", "u", "p")

    def locked(self):
        raise sqlite3.OperationalError("database is locked")

    monkeypatch.setattr(HistoryManager, "_init_db", locked)
    manager = HistoryManager(str(db))
    assert manager.recovered_backup is None and "locked" in manager.unavailable
    assert "non utilizzabile" in caplog.text and os.listdir(tmp_path) == ["history.db"]
    monkeypatch.undo()
    assert len(HistoryManager(str(db)).get_history()) == 1


def test_history_write_failure_does_not_raise(tmp_path, monkeypatch):
    m = HistoryManager(str(tmp_path / "h.db"))
    monkeypatch.setattr(m, "_get_connection", lambda: (_ for _ in ()).throw(sqlite3.OperationalError("database is locked")))
    assert m.add_entry("t", "u", "p") == -1
    m.update_entry(1, "completed")  # no exception


def test_set_aside_moves_wal_and_shm_too(tmp_path):
    from src.storage.sqlite_recovery import set_aside_corrupt_db
    db = tmp_path / "x.db"
    for suffix in ("", "-wal", "-shm"):
        (tmp_path / f"x.db{suffix}").write_bytes(b"d" + suffix.encode())
    backup = set_aside_corrupt_db(str(db))
    assert sorted(os.listdir(tmp_path)) == sorted(os.path.basename(backup) + s for s in ("", "-shm", "-wal"))


def test_main_window_tells_when_history_is_unavailable(qapp, monkeypatch):
    from PySide6.QtWidgets import QMessageBox
    from src.ui.main_window import MainWindow

    monkeypatch.setattr(HistoryManager, "_init_db", lambda self: (_ for _ in ()).throw(sqlite3.OperationalError("database is locked")))
    shown = []
    monkeypatch.setattr(QMessageBox, "warning", staticmethod(lambda *a, **k: shown.append(a[2])))
    MainWindow()
    assert any("cronologia non è accessibile" in t for t in shown)


def test_blocked_move_of_corrupt_file_does_not_crash(tmp_path, monkeypatch):
    db = tmp_path / "history.db"
    db.write_bytes(b"this is not an sqlite database " * 50)
    def deny(*a):
        raise PermissionError("in use")
    monkeypatch.setattr("os.replace", deny)
    m = HistoryManager(str(db))
    assert m.recovered_backup is None and m.unavailable
