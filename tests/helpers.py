import time


def wait_until(qapp, predicate, timeout=5.0):
    """Processes Qt events until predicate() is true (queued signals from worker threads need the UI loop)."""
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        qapp.processEvents()
        if predicate():
            return True
        time.sleep(0.005)
    qapp.processEvents()
    return bool(predicate())
