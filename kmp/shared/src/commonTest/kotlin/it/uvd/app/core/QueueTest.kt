package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import it.uvd.app.core.QueueStatus.*

private fun DownloadQueue.addN(n: Int) = (0 until n).map {
    add(QueueItem(0, "https://example.com/$it", "b", FormatKind.MUXED, "t$it", "Web", "/out"))
}

class QueueTest {
    @Test fun neverMoreThanTheLimitRunAtOnce() {
        val q = DownloadQueue(2); val items = q.addN(5)
        assertEquals(items.take(2).map { it.id }, q.startAvailable().map { it.id })
        assertEquals(2, q.runningCount()); assertTrue(q.startAvailable().isEmpty())
    }

    @Test fun finishedItemFreesASlotInOrder() {
        val q = DownloadQueue(2); val items = q.addN(4); q.startAvailable()
        q.finish(items[0].id, DONE, filePath = "/out/a.mp4")
        assertEquals(listOf(items[2].id), q.startAvailable().map { it.id })
        assertEquals(100.0, q.get(items[0].id)!!.percent); assertEquals("/out/a.mp4", q.get(items[0].id)!!.filePath)
    }

    @Test fun failedItemsFreeSlotsToo() {
        val q = DownloadQueue(1); val items = q.addN(2); q.startAvailable()
        q.finish(items[0].id, FAILED, "boom")
        assertEquals(listOf(items[1].id), q.startAvailable().map { it.id })
    }

    @Test fun cancelQueuedIsImmediateRunningNeedsTheCaller() {
        val q = DownloadQueue(1); val (a, b) = q.addN(2); q.startAvailable()
        assertFalse(q.cancel(b.id)); assertEquals(CANCELLED, q.get(b.id)!!.status)
        assertTrue(q.cancel(a.id)); assertEquals(RUNNING, q.get(a.id)!!.status)
        q.finish(a.id, CANCELLED, "Annullato"); assertEquals(CANCELLED, q.get(a.id)!!.status)
        assertFalse(q.cancel(a.id))
    }

    @Test fun cancelledItemsAreNeverStarted() {
        val q = DownloadQueue(2); val (a, b, c) = q.addN(3); q.cancel(b.id)
        assertEquals(listOf(a.id, c.id), q.startAvailable().map { it.id })
    }

    @Test fun cancelAllReturnsRunningIdsOnly() {
        val q = DownloadQueue(1); val (a, b, c) = q.addN(3); q.startAvailable()
        assertEquals(listOf(a.id), q.cancelAll())
        assertEquals(listOf(CANCELLED, CANCELLED), listOf(q.get(b.id)!!.status, q.get(c.id)!!.status))
    }

    @Test fun finalStateIsNotOverwritten() {
        val q = DownloadQueue(); val (a) = q.addN(1); q.startAvailable()
        q.finish(a.id, DONE); q.finish(a.id, FAILED, "late")
        assertEquals(DONE, q.get(a.id)!!.status)
        assertFailsWith<IllegalArgumentException> { q.finish(a.id, RUNNING) }
    }

    @Test fun progressOnlyAppliesToRunningItems() {
        val q = DownloadQueue(1); val (a, b) = q.addN(2); q.startAvailable()
        q.updateProgress(a.id, 42.0, "42%"); q.cancel(b.id); q.updateProgress(b.id, 99.0)
        assertEquals(42.0, q.get(a.id)!!.percent); assertEquals(0.0, q.get(b.id)!!.percent)
    }

    @Test fun limitIsClampedAndChangesAtRuntime() {
        val q = DownloadQueue(0); assertEquals(1, q.maxConcurrent)
        q.maxConcurrent = 999; assertEquals(MAX_CONCURRENT_LIMIT, q.maxConcurrent)
        q.maxConcurrent = 3; q.addN(5); assertEquals(3, q.startAvailable().size)
    }

    @Test fun unfinishedAndClearFinished() {
        val q = DownloadQueue(); val (a, b) = q.addN(2); assertTrue(q.hasUnfinished()); q.startAvailable()
        q.finish(a.id, DONE); q.cancel(b.id); q.finish(b.id, CANCELLED)
        assertFalse(q.hasUnfinished()); q.clearFinished(); assertTrue(q.items().isEmpty())
    }

    @Test fun removeOnlyDropsFinishedItems() {
        val q = DownloadQueue(1); val items = q.addN(2); q.startAvailable()
        q.remove(items[0].id); assertEquals(2, q.items().size) // running: kept
        q.finish(items[0].id, DONE); q.remove(items[0].id); q.remove(items[1].id)
        assertEquals(listOf(items[1].id), q.items().map { it.id }) // queued: kept
    }
}
