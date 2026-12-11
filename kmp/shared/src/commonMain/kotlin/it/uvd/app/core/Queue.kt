package it.uvd.app.core

enum class QueueStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED, BLOCKED;
    val isFinished get() = this != QUEUED && this != RUNNING
}

const val DEFAULT_MAX_CONCURRENT = 2
const val MAX_CONCURRENT_LIMIT = 6

data class QueueItem(
    val id: Int,
    val url: String,
    val formatId: String,
    val kind: FormatKind,
    val title: String,
    val platform: String,
    val outputDir: String,
    val browser: String? = null,
    val cookieFile: String? = null,
    val expectedBytes: Long? = null,
    val overwrite: Boolean = false,
    val nameSuffix: String = "",
    val options: DownloadOptions = DownloadOptions.NONE,
    val sourceExt: String = "mp4",
    val status: QueueStatus = QueueStatus.QUEUED,
    val percent: Double = 0.0,
    val message: String = "",
    val filePath: String = "",
)

/** Items in insertion order; decides which may start, never more than [maxConcurrent] at once. No threads, no I/O. */
class DownloadQueue(maxConcurrent: Int = DEFAULT_MAX_CONCURRENT) {
    private var items = listOf<QueueItem>()
    private var nextId = 1

    var maxConcurrent: Int = maxConcurrent.coerceIn(1, MAX_CONCURRENT_LIMIT)
        set(value) { field = value.coerceIn(1, MAX_CONCURRENT_LIMIT) }

    fun add(template: QueueItem): QueueItem {
        val item = template.copy(id = nextId++, status = QueueStatus.QUEUED, percent = 0.0, message = "", filePath = "")
        items = items + item
        return item
    }

    fun get(id: Int): QueueItem? = items.firstOrNull { it.id == id }
    fun items(): List<QueueItem> = items
    fun runningCount() = items.count { it.status == QueueStatus.RUNNING }
    fun hasUnfinished() = items.any { !it.status.isFinished }

    private fun update(id: Int, f: (QueueItem) -> QueueItem) {
        items = items.map { if (it.id == id) f(it) else it }
    }

    /** Marks as running (and returns) as many queued items as free slots allow, oldest first. */
    fun startAvailable(): List<QueueItem> {
        val started = mutableListOf<QueueItem>()
        for (item in items) {
            if (runningCount() >= maxConcurrent) break
            if (item.status == QueueStatus.QUEUED) {
                update(item.id) { it.copy(status = QueueStatus.RUNNING) }
                started += get(item.id)!!
            }
        }
        return started
    }

    fun updateProgress(id: Int, percent: Double, message: String = "") {
        update(id) { if (it.status == QueueStatus.RUNNING) it.copy(percent = percent, message = message) else it }
    }

    fun finish(id: Int, status: QueueStatus, message: String = "", filePath: String = "") {
        require(status.isFinished) { "not a final state: $status" }
        update(id) {
            if (it.status.isFinished) it
            else it.copy(status = status, message = message, filePath = filePath, percent = if (status == QueueStatus.DONE) 100.0 else it.percent)
        }
    }

    /** Cancels a queued item at once (false) or asks to stop a running one (true: the caller stops the worker, then finish()). */
    fun cancel(id: Int): Boolean {
        val item = get(id) ?: return false
        if (item.status.isFinished) return false
        if (item.status == QueueStatus.QUEUED) {
            finish(id, QueueStatus.CANCELLED, "Annullato prima dell'avvio")
            return false
        }
        return true
    }

    /** Cancels every queued item; returns the ids of the running ones, which the caller must stop. */
    fun cancelAll(): List<Int> = items.map { it.id }.filter { cancel(it) }

    /** Removes one finished item (a running or queued one must be cancelled first). */
    fun remove(id: Int) {
        items = items.filter { !(it.id == id && it.status.isFinished) }
    }

    fun clearFinished() {
        items = items.filter { !it.status.isFinished }
    }
}
