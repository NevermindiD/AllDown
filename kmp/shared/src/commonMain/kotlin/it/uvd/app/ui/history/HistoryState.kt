package it.uvd.app.ui.history

import it.uvd.app.db.HistoryDao
import it.uvd.app.db.HistoryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

const val PAGE_SIZE = 50
const val MSG_MISSING = "Il file non si trova più: forse è stato spostato o eliminato."
const val MSG_UNAVAILABLE = "Non disponibile"

class HistoryList(val rows: List<HistoryEntry>, val hasMore: Boolean)

val RETRYABLE = setOf("failed", "cancelled", "interrupted")

/** Plain state holder: the list observes the database, so there is no refresh button. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HistoryState(
    private val dao: HistoryDao,
    private val scope: CoroutineScope,
    private val opener: FileOpener,
    private val onRetry: (HistoryEntry) -> Unit = {},
    private val onConvert: (String) -> Unit = {},
    debounceMs: Long = 250,
) {
    val query = MutableStateFlow("")
    private val limit = MutableStateFlow(PAGE_SIZE)

    /** Inline message for one row (id to text), or null. */
    val message = MutableStateFlow<Pair<Long, String>?>(null)

    /** Null until the first database answer, so the screen does not flash "empty". */
    val list: StateFlow<HistoryList?> = combine(query.debounce(debounceMs).onStart { emit("") }, limit, ::Pair)
        .flatMapLatest { (q, l) ->
            // shortcut: unfiltered observe() is only the "table changed" trigger for a search; fine for a personal history.
            dao.observe(l + 1).map { all ->
                val rows = if (q.isBlank()) all else dao.search(q.trim(), l + 1)
                HistoryList(rows.take(l), rows.size > l)
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    fun showMore() { limit.value += PAGE_SIZE }

    fun open(e: HistoryEntry) = withFile(e) { opener.open(it) }

    fun showInFolder(e: HistoryEntry) = withFile(e) { opener.showInFolder(it) }

    private fun withFile(e: HistoryEntry, action: (String) -> Boolean) {
        val path = e.filePath
        message.value = e.id to when {
            path == null || !opener.exists(path) -> MSG_MISSING
            action(path) -> { message.value = null; return }
            else -> MSG_UNAVAILABLE
        }
    }

    fun retry(e: HistoryEntry) = onRetry(e)

    /** "Converti": opens the Convertitore with this file. */
    fun convert(e: HistoryEntry) {
        val path = e.filePath
        if (path == null || !opener.exists(path)) message.value = e.id to MSG_MISSING else { message.value = null; onConvert(path) }
    }

    fun remove(e: HistoryEntry) { scope.launch { dao.delete(e.id) } }

    fun clear() { scope.launch { dao.clear() } }
}
