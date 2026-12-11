import time

from PySide6.QtCore import QThread, Signal

from src.ui.worker import AnalysisWorker, ConversionWorker, DownloadWorker, ProbeWorker, WorkerTracker


def test_custom_signals_do_not_shadow_qthread_finished():
    for cls in (AnalysisWorker, DownloadWorker, ConversionWorker, ProbeWorker):
        assert cls.finished is QThread.finished, f"{cls.__name__} overrides QThread.finished"
        assert hasattr(cls, "succeeded")
    for cls in (AnalysisWorker, DownloadWorker, ConversionWorker):
        assert hasattr(cls, "failed") and not hasattr(cls, "error")


class Sleeper(QThread):
    done = Signal()

    def run(self):
        time.sleep(0.2)
        self.done.emit()


def test_tracker_keeps_worker_until_thread_ended_then_drops_it(qapp):
    tracker = WorkerTracker()
    w = Sleeper()
    tracker.start(w)
    assert tracker.count() == 1 and tracker.busy()
    assert tracker.wait_all(5000)
    deadline = time.monotonic() + 5
    while tracker.count() and time.monotonic() < deadline:
        qapp.processEvents()
        time.sleep(0.01)
    assert tracker.count() == 0 and not tracker.busy()


def test_widgets_track_their_workers(qapp, monkeypatch, history):
    from src.ui.main_window import MainWindow

    w = MainWindow()
    assert w.download_widget.workers.count() == 0
    assert w.converter_widget.workers.count() == 0


class LoopWorker(QThread):
    """Runs until cancelled, like a download waiting for its next progress event."""

    def __init__(self):
        super().__init__()
        self.cancelled = False

    def cancel(self):
        self.cancelled = True

    def run(self):
        while not self.cancelled:
            time.sleep(0.01)


class StubbornWorker(QThread):
    """Ignores cancellation (e.g. an analysis blocked in the network)."""

    def run(self):
        time.sleep(30)


def _window(qapp):
    from src.ui.main_window import MainWindow

    w = MainWindow()
    w.show()
    return w


def test_closing_while_busy_asks_and_can_be_refused(qapp, monkeypatch):
    w = _window(qapp)
    worker = LoopWorker()
    w.download_widget.download_worker = worker
    w.download_widget.workers.start(worker)
    monkeypatch.setattr(w, "_ask_close", lambda: False)
    assert w.close() is False and w.isVisible()
    assert worker.isRunning() and not worker.cancelled
    monkeypatch.setattr(w, "_ask_close", lambda: True)
    assert w.close() is True
    assert worker.cancelled and not worker.isRunning()


def test_closing_when_idle_does_not_ask(qapp, monkeypatch):
    w = _window(qapp)
    monkeypatch.setattr(w, "_ask_close", lambda: (_ for _ in ()).throw(AssertionError("must not ask")))
    assert w.close() is True


def test_conversion_is_cancelled_on_close(qapp, monkeypatch):
    w = _window(qapp)
    worker = LoopWorker()
    w.converter_widget.conversion_worker = worker
    w.converter_widget.workers.start(worker)
    monkeypatch.setattr(w, "_ask_close", lambda: True)
    assert w.close() is True
    assert worker.cancelled and not worker.isRunning()


def test_shutdown_terminates_a_thread_that_ignores_cancellation(qapp):
    tracker = WorkerTracker()
    w = StubbornWorker()
    tracker.start(w)
    assert tracker.shutdown(timeout_ms=200) is False
    assert not w.isRunning()
