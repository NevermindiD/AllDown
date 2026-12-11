from src.single_instance import acquire_single_instance_lock


def test_second_acquire_fails_until_release(tmp_path):
    path = str(tmp_path / "app.lock")
    first = acquire_single_instance_lock(path)
    assert first is not None
    assert acquire_single_instance_lock(path) is None
    first.unlock()
    second = acquire_single_instance_lock(path)
    assert second is not None
    second.unlock()
