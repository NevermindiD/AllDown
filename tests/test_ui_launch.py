import os
import pytest
from PySide6.QtWidgets import QApplication
from src.ui.main_window import MainWindow


def test_main_window_components(qapp):
    window = MainWindow()
    assert window.windowTitle() == "Universal Video Downloader"
    assert window.tabs.count() == 3
    assert window.download_widget is not None
    assert window.converter_widget is not None
    assert window.history_widget is not None
    assert window.download_widget.url_input.text() == ""
    assert window.download_widget.btn_download.isEnabled() is False


def test_enter_key_triggers_analysis_then_download(qapp, monkeypatch):
    window = MainWindow()
    dw = window.download_widget

    analysis_called = []
    download_called = []

    monkeypatch.setattr(dw, "_start_analysis", lambda: analysis_called.append(True))
    monkeypatch.setattr(dw, "_start_download", lambda: download_called.append(True))

    # 1. User inputs URL and presses Enter initially -> triggers analysis
    dw.url_input.setText("https://example.com/video")
    dw._handle_enter_action()
    assert len(analysis_called) == 1
    assert len(download_called) == 0

    # 2. Simulate analysis completion
    from src.models.video_info import VideoMetadata, VideoFormat
    fake_meta = VideoMetadata(
        id="123",
        title="Test Video",
        platform="Web",
        formats=[VideoFormat("best", "mp4", "1080p", height=1080)],
        webpage_url="https://example.com/video"
    )
    dw._on_analysis_success(fake_meta)
    assert dw.btn_download.isEnabled() is True
    assert dw.current_metadata == fake_meta

    # 3. User presses Enter again -> triggers download!
    dw._handle_enter_action()
    assert len(analysis_called) == 1
    assert len(download_called) == 1

    # 4. User modifies URL -> resets metadata and triggers analysis on Enter
    dw.url_input.setText("https://example.com/another_video")
    assert dw.current_metadata is None
    assert dw.btn_download.isEnabled() is False

    dw._handle_enter_action()
    assert len(analysis_called) == 2
    assert len(download_called) == 1


def test_physical_key_event_enter(qapp, monkeypatch):
    from PySide6.QtCore import Qt
    from PySide6.QtGui import QKeyEvent
    from src.models.video_info import VideoMetadata, VideoFormat

    window = MainWindow()
    dw = window.download_widget

    analysis_calls = 0
    download_calls = 0

    def mock_analyze():
        nonlocal analysis_calls
        analysis_calls += 1

    def mock_download():
        nonlocal download_calls
        download_calls += 1

    monkeypatch.setattr(dw, "_start_analysis", mock_analyze)
    monkeypatch.setattr(dw, "_start_download", mock_download)

    # 1. Type URL and dispatch Key_Return to url_input
    dw.url_input.setText("https://example.com/test")
    ev_return = QKeyEvent(QKeyEvent.KeyPress, Qt.Key_Return, Qt.NoModifier)
    qapp.sendEvent(dw.url_input, ev_return)
    assert analysis_calls == 1
    assert download_calls == 0

    # 2. Simulate analysis finished
    fake_meta = VideoMetadata(
        id="999",
        title="Sample",
        platform="Web",
        formats=[VideoFormat("best", "mp4", "720p", height=720)],
        webpage_url="https://example.com/test"
    )
    dw._on_analysis_success(fake_meta)
    assert dw.btn_download.isEnabled() is True

    # 3. Dispatch Key_Return on format_combo -> triggers download!
    qapp.sendEvent(dw.format_combo, ev_return)
    assert download_calls == 1

    # 4. Dispatch Key_Enter (numeric keypad Enter) on dw -> triggers download!
    ev_keypad_enter = QKeyEvent(QKeyEvent.KeyPress, Qt.Key_Enter, Qt.NoModifier)
    qapp.sendEvent(dw.btn_download, ev_keypad_enter)
    assert download_calls == 2




def test_progress_bar_is_indeterminate_when_total_unknown(qapp):
    from src.models.video_info import DownloadProgress

    dw = MainWindow().download_widget
    dw._on_download_progress(DownloadProgress(status="downloading", percent=-1.0))
    assert dw.progress_bar.maximum() == 0
    dw._on_download_progress(DownloadProgress(status="downloading", percent=40.0))
    assert dw.progress_bar.maximum() == 100 and dw.progress_bar.value() == 40


def test_one_history_manager_is_shared_everywhere(qapp):
    w = MainWindow()
    assert w.download_widget.history_manager is w.history_manager
    assert w.converter_widget.history_manager is w.history_manager
    assert w.history_widget.history_manager is w.history_manager


def test_download_worker_gets_the_shared_history_manager(qapp, monkeypatch):
    from src.models.video_info import VideoFormat, VideoMetadata
    from src.ui import download_widget

    captured = {}

    class FakeWorker:
        def __init__(self, **kw):
            captured.update(kw)
            from PySide6.QtCore import QObject, Signal

            class Sig(QObject):
                progress = Signal(object)
                succeeded = Signal(str)
                failed = Signal(str)
                cancelled = Signal()
                finished = Signal()
            self.sig = Sig()
            self.progress, self.succeeded, self.failed, self.cancelled, self.finished = (
                self.sig.progress, self.sig.succeeded, self.sig.failed, self.sig.cancelled, self.sig.finished)

        def start(self):
            pass

        def isRunning(self):
            return False

    monkeypatch.setattr(download_widget, "DownloadWorker", FakeWorker)
    w = MainWindow()
    dw = w.download_widget
    dw.url_input.setText("https://example.com/v")
    dw._on_analysis_success(VideoMetadata(id="1", title="T", platform="Web", webpage_url="https://example.com/v",
                                          formats=[VideoFormat("best", "mp4", "720p", height=720)]))
    dw._start_download()
    assert captured["history_manager"] is w.history_manager


def test_thumbnail_urls_are_limited_to_http(qapp):
    from src.ui.download_widget import DownloadWidget

    ok = DownloadWidget.is_loadable_thumbnail_url
    assert ok("https://i.ytimg.com/vi/x/hq.jpg") and ok("http://example.com/a.png")
    assert not ok("file:///etc/passwd") and not ok("ftp://example.com/a.png") and not ok("javascript:alert(1)")


def test_non_http_thumbnail_is_never_requested(qapp, monkeypatch):
    dw = MainWindow().download_widget
    requested = []
    monkeypatch.setattr(dw.net_manager, "get", lambda req: requested.append(req))
    dw._load_thumbnail("file:///etc/passwd")
    assert requested == []
    assert "Anteprima" in dw.thumb_label.text()


def test_oversized_thumbnail_is_aborted(qapp):
    from src.ui.download_widget import DownloadWidget, THUMB_MAX_BYTES

    class Reply:
        aborted = False

        def abort(self):
            self.aborted = True

    small, big_received, big_announced = Reply(), Reply(), Reply()
    DownloadWidget._limit_thumbnail(small, 1000, 2000)
    DownloadWidget._limit_thumbnail(big_received, THUMB_MAX_BYTES + 1, -1)
    DownloadWidget._limit_thumbnail(big_announced, 10, THUMB_MAX_BYTES + 1)
    assert (small.aborted, big_received.aborted, big_announced.aborted) == (False, True, True)


from src.ui.download_widget import PanelState


def controls(dw):
    return {
        "url": dw.url_input.isEnabled(), "paste": dw.btn_paste.isEnabled(), "analyze": dw.btn_analyze.isEnabled(),
        "browser": dw.browser_combo.isEnabled(), "details": dw.details_group.isEnabled(),
        "format": dw.format_combo.isEnabled(), "download": dw.btn_download.isEnabled(),
        "cancel": dw.btn_cancel.isEnabled(), "browse": dw.btn_browse.isEnabled(),
    }


def make_meta(url="https://example.com/v"):
    from src.models.video_info import VideoFormat, VideoMetadata

    return VideoMetadata(id="1", title="T", platform="Web", webpage_url=url,
                         formats=[VideoFormat("best", "mp4", "720p", height=720)])


def test_state_idle_controls(qapp):
    dw = MainWindow().download_widget
    assert dw.state == PanelState.IDLE
    assert controls(dw) == {"url": True, "paste": True, "analyze": True, "browser": True, "details": False,
                            "format": False, "download": False, "cancel": False, "browse": True}


def test_state_analyzing_locks_url_and_paste(qapp, monkeypatch):
    dw = MainWindow().download_widget
    monkeypatch.setattr(dw.workers, "start", lambda worker: None)  # do not run a real analysis
    dw.url_input.setText("https://example.com/v")
    dw._start_analysis()
    assert dw.state == PanelState.ANALYZING
    assert controls(dw) == {"url": False, "paste": False, "analyze": False, "browser": False, "details": False,
                            "format": False, "download": False, "cancel": False, "browse": True}


def test_state_ready_then_downloading_then_back_to_ready(qapp, monkeypatch):
    from src.ui import download_widget

    class Stub:
        def __init__(self, **kw):
            pass

        def isRunning(self):
            return False

        def __getattr__(self, name):
            return type("S", (), {"connect": lambda *a: None})()

    monkeypatch.setattr(download_widget, "DownloadWorker", Stub)
    dw = MainWindow().download_widget
    monkeypatch.setattr(dw.workers, "start", lambda worker: None)
    dw.url_input.setText("https://example.com/v")
    dw._on_analysis_success(make_meta())
    assert dw.state == PanelState.READY
    assert controls(dw) == {"url": True, "paste": True, "analyze": True, "browser": True, "details": True,
                            "format": True, "download": True, "cancel": False, "browse": True}
    dw._start_download()
    assert dw.state == PanelState.DOWNLOADING
    assert controls(dw) == {"url": False, "paste": False, "analyze": False, "browser": False, "details": True,
                            "format": False, "download": False, "cancel": True, "browse": False}
    dw._reset_download_ui()
    assert dw.state == PanelState.READY


def test_analysis_error_returns_to_idle(qapp, monkeypatch):
    from PySide6.QtWidgets import QMessageBox

    monkeypatch.setattr(QMessageBox, "critical", staticmethod(lambda *a, **k: None))
    dw = MainWindow().download_widget
    dw._set_state(PanelState.ANALYZING)
    dw._on_analysis_error("boom")
    assert dw.state == PanelState.IDLE and dw.btn_analyze.isEnabled()


def test_late_analysis_result_for_another_url_is_discarded(qapp):
    dw = MainWindow().download_widget
    dw.url_input.setText("https://example.com/new")
    dw._on_analysis_success(make_meta("https://example.com/old"))
    assert dw.current_metadata is None and dw.state == PanelState.IDLE and not dw.btn_download.isEnabled()


def test_truncated_url_does_not_count_as_the_analyzed_one(qapp, monkeypatch):
    dw = MainWindow().download_widget
    dw.url_input.setText("https://example.com/video?id=123456")
    dw._on_analysis_success(make_meta("https://example.com/video?id=123456"))
    assert dw.state == PanelState.READY
    started = []
    monkeypatch.setattr(dw, "_start_download", lambda: started.append(1))
    monkeypatch.setattr(dw, "_start_analysis", lambda: started.append("analysis"))
    dw.url_input.setText("https://example.com/video?id=1234")  # a prefix of the analyzed URL
    assert dw.current_metadata is None and dw.state == PanelState.IDLE
    dw._handle_enter_action()
    assert started == ["analysis"]


def _png_bytes():
    from PySide6.QtCore import QBuffer, QIODevice
    from PySide6.QtGui import QColor, QImage

    img = QImage(8, 8, QImage.Format_RGB32)
    img.fill(QColor("red"))
    buf = QBuffer()
    buf.open(QIODevice.WriteOnly)
    img.save(buf, "PNG")
    return bytes(buf.data())


class FakeReply:
    def __init__(self, data):
        self._data = data
        self.aborted = False
        self.deleted = False

    def error(self):
        from PySide6.QtNetwork import QNetworkReply

        return QNetworkReply.NoError

    def readAll(self):
        return self._data

    def abort(self):
        self.aborted = True

    def deleteLater(self):
        self.deleted = True


def test_late_thumbnail_from_an_old_request_is_ignored(qapp):
    dw = MainWindow().download_widget
    dw._cancel_thumbnail()
    old_token = dw._thumb_token
    dw._cancel_thumbnail()  # a newer analysis started
    reply = FakeReply(_png_bytes())
    before = dw.thumb_label.pixmap().cacheKey()
    dw._on_thumbnail_loaded(reply, old_token)
    assert dw.thumb_label.pixmap().cacheKey() == before  # untouched
    assert reply.deleted


def test_current_thumbnail_is_shown(qapp):
    dw = MainWindow().download_widget
    reply = FakeReply(_png_bytes())
    dw._on_thumbnail_loaded(reply, dw._thumb_token)
    assert dw.thumb_label.pixmap() is not None and not dw.thumb_label.pixmap().isNull()


def test_new_analysis_clears_thumbnail_and_aborts_pending_request(qapp, monkeypatch):
    dw = MainWindow().download_widget
    pending = FakeReply(b"")
    dw._thumb_reply = pending
    dw.thumb_label.setPixmap(dw.thumb_label.grab())  # something visible from the previous video
    monkeypatch.setattr(dw.workers, "start", lambda worker: None)
    dw.url_input.setText("https://example.com/next")
    dw._start_analysis()
    assert pending.aborted
    assert "Anteprima" in dw.thumb_label.text()


def test_remember_browser_toggle_saves_preference(qapp):
    w = MainWindow()
    dw = w.download_widget
    dw.browser_combo.setCurrentIndex(dw.browser_combo.findData("firefox"))
    dw._on_browser_changed(0)
    assert dw.btn_remember_browser.isChecked() is False

    # Toggle remember on
    dw.btn_remember_browser.setChecked(True)
    assert w.settings.get("remember_browser") is True
    assert w.settings.get("browser") == "firefox"

    # Toggle remember off
    dw.btn_remember_browser.setChecked(False)
    assert w.settings.get("remember_browser") is False
    assert w.settings.get("browser") is None
