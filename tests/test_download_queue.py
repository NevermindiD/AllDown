import pytest

from src.core.download_queue import (
    CANCELLED, DONE, FAILED, QUEUED, RUNNING, DownloadQueue, MAX_CONCURRENT_LIMIT,
)


def add(q, n=1, title="t"):
    return [q.add(f"https://example.com/{i}", "b", "muxed", f"{title}{i}", "Web", "/out") for i in range(n)]


def test_never_more_than_the_limit_run_at_once():
    q = DownloadQueue(max_concurrent=2)
    items = add(q, 5)
    first = q.start_available()
    assert [i.id for i in first] == [items[0].id, items[1].id]
    assert q.running_count() == 2
    assert q.start_available() == []  # no free slot


def test_a_finished_item_frees_a_slot_in_order():
    q = DownloadQueue(max_concurrent=2)
    items = add(q, 4)
    q.start_available()
    q.finish(items[0].id, DONE, file_path="/out/a.mp4")
    nxt = q.start_available()
    assert [i.id for i in nxt] == [items[2].id]
    assert items[0].percent == 100.0 and items[0].file_path == "/out/a.mp4"


def test_failed_items_free_slots_too():
    q = DownloadQueue(max_concurrent=1)
    items = add(q, 2)
    q.start_available()
    q.finish(items[0].id, FAILED, "boom")
    assert [i.id for i in q.start_available()] == [items[1].id]


def test_cancel_queued_is_immediate_and_running_needs_the_caller():
    q = DownloadQueue(max_concurrent=1)
    a, b = add(q, 2)
    q.start_available()
    assert q.cancel(b.id) is False and b.status == CANCELLED  # was queued: done
    assert q.cancel(a.id) is True and a.status == RUNNING     # running: caller stops the worker
    q.finish(a.id, CANCELLED, "Annullato")
    assert a.status == CANCELLED
    assert q.cancel(a.id) is False  # already final


def test_cancelled_items_are_never_started():
    q = DownloadQueue(max_concurrent=2)
    a, b, c = add(q, 3)
    q.cancel(b.id)
    assert [i.id for i in q.start_available()] == [a.id, c.id]


def test_cancel_all_returns_running_ids_only():
    q = DownloadQueue(max_concurrent=1)
    a, b, c = add(q, 3)
    q.start_available()
    assert q.cancel_all() == [a.id]
    assert (b.status, c.status) == (CANCELLED, CANCELLED)


def test_final_state_is_not_overwritten():
    q = DownloadQueue()
    (a,) = add(q)
    q.start_available()
    q.finish(a.id, DONE)
    q.finish(a.id, FAILED, "late")
    assert a.status == DONE
    with pytest.raises(ValueError):
        q.finish(a.id, RUNNING)


def test_progress_only_applies_to_running_items():
    q = DownloadQueue(max_concurrent=1)
    a, b = add(q, 2)
    q.start_available()
    q.update_progress(a.id, 42.0, "42%")
    q.cancel(b.id)
    q.update_progress(b.id, 99.0)
    assert a.percent == 42.0 and b.percent == 0.0


def test_limit_is_clamped_and_can_change_at_runtime():
    q = DownloadQueue(max_concurrent=0)
    assert q.max_concurrent == 1
    q.max_concurrent = 999
    assert q.max_concurrent == MAX_CONCURRENT_LIMIT
    q.max_concurrent = 3
    add(q, 5)
    assert len(q.start_available()) == 3


def test_unfinished_and_clear_finished():
    q = DownloadQueue()
    a, b = add(q, 2)
    assert q.has_unfinished()
    q.start_available()
    q.finish(a.id, DONE)
    q.cancel(b.id)
    q.finish(b.id, CANCELLED)
    assert not q.has_unfinished()
    q.clear_finished()
    assert q.items() == []
