import threading

import pytest
from PySide6.QtCore import QThread, Signal

from src.core.download_queue import CANCELLED, DONE, FAILED, QUEUED, RUNNING
from src.models.video_info import DownloadProgress
from src.ui import queue_panel as qp_module
from src.ui.queue_panel import QueuePanel
from tests.helpers import wait_until

CREATED = []


class FakeWorker(QThread):
    """Behaves like DownloadWorker but finishes only when the test says so."""
    progress = Signal(DownloadProgress)
    succeeded = Signal(str)
    failed = Signal(str)
    cancelled = Signal()

    def __init__(self, url, **kw):
        super().__init__()
        self.url = url
        self.kw = kw
        self.release = threading.Event()
        self.outcome = "ok"
        self._cancel = False
        CREATED.append(self)

    def cancel(self):
        self._cancel = True
        self.release.set()

    def run(self):
        self.progress.emit(DownloadProgress(status="downloading", percent=50.0, message="50%"))
        self.release.wait(10)
        if self._cancel:
            self.cancelled.emit()
        elif self.outcome == "fail":
            self.failed.emit("Errore di prova")
        else:
            self.succeeded.emit(f"/out/{self.url[-1]}.mp4")


@pytest.fixture
def panel(qapp, history, settings, monkeypatch):
    CREATED.clear()
    monkeypatch.setattr(qp_module, "DownloadWorker", FakeWorker)
    finished = []
    p = QueuePanel(history, settings, on_item_finished=lambda: finished.append(1))
    p.finished_calls = finished
    yield p
    for w in CREATED:
        w.release.set()
    p.workers.wait_all(3000)


def add(panel, n):
    return [panel.add(f"https://example.com/{i}", "b", "muxed", f"Video {i}", "Web", "/out") for i in range(n)]


def statuses(panel):
    return [i.status for i in panel.queue.items()]


def test_only_the_allowed_number_of_downloads_start(panel):
    add(panel, 3)
    assert statuses(panel) == [RUNNING, RUNNING, QUEUED]
    assert len(CREATED) == 2


def test_finishing_one_starts_the_next_and_notifies(panel, qapp):
    add(panel, 3)
    CREATED[0].release.set()
    assert wait_until(qapp, lambda: statuses(panel) == [DONE, RUNNING, RUNNING])
    assert len(CREATED) == 3 and panel.finished_calls == [1]
    assert panel.queue.items()[0].file_path == "/out/0.mp4"


def test_a_failure_is_recorded_and_the_queue_goes_on(panel, qapp):
    add(panel, 3)
    CREATED[0].outcome = "fail"
    CREATED[0].release.set()
    assert wait_until(qapp, lambda: statuses(panel)[:1] == [FAILED] and len(CREATED) == 3)
    assert panel.queue.items()[0].message == "Errore di prova"


def test_cancel_a_queued_item_removes_it_from_the_line(panel):
    add(panel, 3)
    panel._cancel_item(panel.queue.items()[2].id)
    assert statuses(panel) == [RUNNING, RUNNING, CANCELLED] and len(CREATED) == 2


def test_cancel_a_running_item_stops_its_worker_and_frees_the_slot(panel, qapp):
    add(panel, 3)
    panel._cancel_item(panel.queue.items()[0].id)
    assert wait_until(qapp, lambda: statuses(panel) == [CANCELLED, RUNNING, RUNNING])
    assert CREATED[0]._cancel is True


def test_progress_is_shown_in_the_row(panel, qapp):
    add(panel, 1)
    assert wait_until(qapp, lambda: panel.queue.items()[0].percent == 50.0)
    assert panel.table.cellWidget(0, 2).value() == 50


def test_raising_the_limit_starts_waiting_items_and_is_remembered(panel, settings):
    add(panel, 4)
    assert len(CREATED) == 2
    panel.spin_max.setValue(4)
    assert len(CREATED) == 4 and settings.get("max_concurrent_downloads") == 4


def test_saved_limit_is_used_at_startup(qapp, history, settings, monkeypatch):
    monkeypatch.setattr(qp_module, "DownloadWorker", FakeWorker)
    settings.set("max_concurrent_downloads", 3)
    p = QueuePanel(history, settings)
    assert p.queue.max_concurrent == 3 and p.spin_max.value() == 3


def test_shutdown_cancels_everything_and_waits(panel, qapp):
    add(panel, 4)
    assert panel.is_busy()
    assert panel.shutdown(5000) is True
    qapp.processEvents()
    assert all(w.isFinished() for w in CREATED)
    assert not panel.queue.has_unfinished()


def test_clear_finished_keeps_active_items(panel, qapp):
    add(panel, 3)
    CREATED[0].release.set()
    assert wait_until(qapp, lambda: statuses(panel)[0] == DONE)
    panel._clear_finished()
    assert len(panel.queue.items()) == 2 and panel.table.rowCount() == 2


def test_each_row_has_a_cancel_button_until_it_ends(panel, qapp):
    add(panel, 1)
    assert panel.table.cellWidget(0, 3) is not None
    CREATED[0].release.set()
    assert wait_until(qapp, lambda: statuses(panel) == [DONE])
    assert panel.table.cellWidget(0, 3) is None


def test_download_widget_queues_the_selected_format(qapp, history, settings, monkeypatch):
    from src.models.video_info import VideoFormat, VideoMetadata
    from src.ui.download_widget import DownloadWidget

    monkeypatch.setattr(qp_module, "DownloadWorker", FakeWorker)
    CREATED.clear()
    dw = DownloadWidget(history_manager=history, settings=settings)
    dw.url_input.setText("https://example.com/v")
    meta = VideoMetadata(id="1", title="Clip", platform="Web", webpage_url="https://example.com/v",
                         formats=[VideoFormat("18", "mp4", "360p", height=360, filesize=1234, kind="muxed")])
    dw._on_analysis_success(meta)
    assert dw.btn_queue.isEnabled()
    dw._queue_current()
    item = dw.queue_panel.queue.items()[0]
    assert (item.url, item.format_id, item.kind, item.title, item.expected_bytes) == (
        "https://example.com/v", "18", "muxed", "Clip", 1234)
    assert dw.is_busy()
    dw.queue_panel.shutdown(3000)
    assert wait_until(qapp, lambda: not dw.is_busy())


def test_closing_the_window_with_a_running_queue_asks_and_cancels(qapp, monkeypatch):
    from src.ui.main_window import MainWindow

    monkeypatch.setattr(qp_module, "DownloadWorker", FakeWorker)
    CREATED.clear()
    w = MainWindow()
    w.show()
    w.download_widget.queue_panel.add("https://example.com/1", "b", "muxed", "V", "Web", "/out")
    asked = []
    monkeypatch.setattr(w, "_ask_close", lambda: asked.append(1) or True)
    assert w.close() is True
    assert asked == [1] and CREATED[0]._cancel is True and CREATED[0].isFinished()


from src.models.video_info import VideoFormat, VideoMetadata
from src.ui.download_widget import DownloadWidget


def _ready_widget(history, settings, tmp_path, fmt):
    dw = DownloadWidget(history_manager=history, settings=settings)
    dw.dest_input.setText(str(tmp_path))
    dw.url_input.setText("https://example.com/v")
    dw._on_analysis_success(VideoMetadata(id="vid42", title="Clip", platform="Web",
                                          webpage_url="https://example.com/v", formats=[fmt]))
    return dw


def test_expected_extension_per_kind():
    ext = DownloadWidget.expected_extension
    assert ext(VideoFormat("1", "webm", kind="video")) == "mp4"
    assert ext(VideoFormat("1", "mp4", kind="auto_best")) == "mp4"
    assert ext(VideoFormat("1", "mp3", kind="audio_extract")) == "mp3"
    assert ext(VideoFormat("1", "webm", kind="muxed")) == "webm"
    assert ext(VideoFormat("1", "m4a", kind="audio")) == "m4a"


@pytest.mark.parametrize("choice, expected", [("replace", (True, "")), ("rename", (False, " (1)")), ("cancel", None)])
def test_existing_download_asks_and_returns_the_choice(qapp, history, settings, tmp_path, monkeypatch, choice, expected):
    fmt = VideoFormat("18", "mp4", "360p", height=360, kind="muxed")
    dw = _ready_widget(history, settings, tmp_path, fmt)
    (tmp_path / "Clip [vid42].mp4").write_bytes(b"x")
    asked = []
    monkeypatch.setattr(dw, "_ask_existing_download", lambda path: asked.append(path) or choice)
    assert dw._resolve_existing_file(fmt) == expected
    assert asked and asked[0].endswith("Clip [vid42].mp4")


def test_no_question_when_nothing_exists_or_another_extension_exists(qapp, history, settings, tmp_path, monkeypatch):
    fmt = VideoFormat("18", "mp4", "360p", height=360, kind="muxed")
    dw = _ready_widget(history, settings, tmp_path, fmt)
    (tmp_path / "Clip [vid42].mp3").write_bytes(b"x")  # same video, different product
    monkeypatch.setattr(dw, "_ask_existing_download", lambda path: (_ for _ in ()).throw(AssertionError("no question")))
    assert dw._resolve_existing_file(fmt) == (False, "")


def test_cancelling_the_question_starts_nothing(qapp, history, settings, tmp_path, monkeypatch):
    from src.ui import download_widget

    fmt = VideoFormat("18", "mp4", "360p", height=360, kind="muxed")
    dw = _ready_widget(history, settings, tmp_path, fmt)
    (tmp_path / "Clip [vid42].mp4").write_bytes(b"x")
    monkeypatch.setattr(dw, "_ask_existing_download", lambda path: "cancel")
    created = []
    monkeypatch.setattr(download_widget, "DownloadWorker", lambda **kw: created.append(kw))
    dw._start_download()
    dw._queue_current()
    assert created == [] and dw.queue_panel.queue.items() == []
    assert dw.state.value == "ready"


def test_rename_choice_is_passed_to_the_download_and_the_queue(qapp, history, settings, tmp_path, monkeypatch):
    from src.ui import download_widget

    monkeypatch.setattr(qp_module, "DownloadWorker", FakeWorker)
    CREATED.clear()
    fmt = VideoFormat("18", "mp4", "360p", height=360, kind="muxed")
    dw = _ready_widget(history, settings, tmp_path, fmt)
    (tmp_path / "Clip [vid42].mp4").write_bytes(b"x")
    monkeypatch.setattr(dw, "_ask_existing_download", lambda path: "rename")
    dw._queue_current()
    item = dw.queue_panel.queue.items()[0]
    assert item.name_suffix == " (1)" and item.overwrite is False
    assert CREATED[0].kw["name_suffix"] == " (1)" and CREATED[0].kw["overwrite"] is False
    dw.queue_panel.shutdown(3000)

    captured = {}

    class Stub:
        def __init__(self, **kw):
            captured.update(kw)

        def isRunning(self):
            return False

        def __getattr__(self, name):
            return type("S", (), {"connect": lambda *a: None})()

    monkeypatch.setattr(download_widget, "DownloadWorker", Stub)
    monkeypatch.setattr(dw.workers, "start", lambda w: None)
    monkeypatch.setattr(dw, "_ask_existing_download", lambda path: "replace")
    dw._start_download()
    assert captured["overwrite"] is True and captured["name_suffix"] == ""
