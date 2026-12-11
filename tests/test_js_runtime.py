from src.core import js_runtime


def test_prefers_deno_then_node(monkeypatch):
    paths = {"node": "/usr/bin/node", "deno": "/opt/deno"}
    monkeypatch.setattr(js_runtime.shutil, "which", lambda n: paths.get(n))
    assert js_runtime.detect_js_runtime() == ("deno", "/opt/deno")
    del paths["deno"]
    assert js_runtime.ydl_js_options() == {"js_runtimes": {"node": {"path": "/usr/bin/node"}}}


def test_no_runtime_gives_no_options(monkeypatch):
    monkeypatch.setattr(js_runtime.shutil, "which", lambda n: None)
    assert js_runtime.detect_js_runtime() is None
    assert js_runtime.ydl_js_options() == {}


def test_main_window_shows_js_badge(qapp, monkeypatch):
    from src.ui import main_window
    monkeypatch.setattr(main_window, "detect_js_runtime", lambda: ("node", "/usr/bin/node"))
    from src.ui.main_window import MainWindow
    assert MainWindow().js_badge.text() == "JS: node"
    monkeypatch.setattr(main_window, "detect_js_runtime", lambda: None)
    assert MainWindow().js_badge.text() == "JS: assente"
