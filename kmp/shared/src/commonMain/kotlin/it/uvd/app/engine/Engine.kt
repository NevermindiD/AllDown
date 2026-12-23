package it.uvd.app.engine

import it.uvd.app.core.DownloadOptions
import it.uvd.app.core.FormatKind
import it.uvd.app.core.PlaylistEntry
import it.uvd.app.core.PlaylistInfo
import it.uvd.app.core.UserError
import it.uvd.app.core.VideoMetadata
import kotlinx.coroutines.flow.Flow

/** How to log in to sites that need it: cookies read from a browser, or a cookies.txt file. Never logged. */
sealed interface AuthOptions {
    data class Browser(val name: String) : AuthOptions
    data class CookiesFile(val path: String) : AuthOptions
}

/** What `analyze` returns: the metadata plus yt-dlp warnings worth showing (e.g. missing JavaScript runtime). */
data class AnalysisResult(val metadata: VideoMetadata, val warnings: List<String> = emptyList())

/** Thrown by [VideoEngine.analyze] with a message ready for the user; [playlist] is set when the link is a playlist (not an error to show). */
class EngineException(val error: UserError, val playlist: PlaylistInfo? = null) : Exception(error.message)

data class DownloadRequest(
    val id: Int,
    val url: String,
    val videoId: String,
    val title: String,
    val formatId: String,
    val kind: FormatKind,
    val outputDir: String,
    val auth: AuthOptions? = null,
    val overwrite: Boolean = false,
    /** " (1)", " (2)"... appended after "[id]" so a second copy does not replace the first. */
    val nameSuffix: String = "",
    val options: DownloadOptions = DownloadOptions.NONE,
    /** Extension of the chosen stream; decides what can be embedded when it is kept as it is. */
    val sourceExt: String = "mp4",
)

sealed interface DownloadEvent {
    /** [phase] counts the streams downloaded so far (video then audio give two 0..100 series). */
    data class Progress(val percent: Double, val speed: String?, val eta: String?, val phase: Int) : DownloadEvent
    data object Merging : DownloadEvent
    data class Done(val path: String) : DownloadEvent
    data class Failed(val error: UserError) : DownloadEvent
    data object Cancelled : DownloadEvent
}

/** [after] is the version once finished; [error] is set when the update failed (the old version keeps working). */
data class UpdateResult(val before: String?, val after: String?, val error: UserError? = null) {
    val updated: Boolean get() = error == null && after != null && after != before
}

interface VideoEngine {
    suspend fun analyze(url: String, auth: AuthOptions? = null): AnalysisResult

    /** Next page of a playlist: the entries from position [start] (1-based), at most [it.uvd.app.core.MAX_PLAYLIST_SHOWN]. */
    suspend fun playlistPage(url: String, start: Int, auth: AuthOptions? = null): List<PlaylistEntry> = emptyList()

    /** Cold flow: collecting starts the download, cancelling the collection cancels it and removes partial files. */
    fun download(request: DownloadRequest): Flow<DownloadEvent>

    /** Stops download [id]; its flow then emits [DownloadEvent.Cancelled]. */
    suspend fun cancel(id: Int)
    suspend fun version(): String?
    suspend fun update(): UpdateResult
}

data class ConvertRequest(
    val id: Int,
    val inputPath: String,
    val outputPath: String,
    val targetFormat: String,
    val audioBitrate: String = "192k",
    val videoQuality: String = "medium",
    val removeAudio: Boolean = false,
)

sealed interface ConvertEvent {
    /** [percent] is null when the input duration is unknown (indeterminate). */
    data class Progress(val percent: Double?) : ConvertEvent
    data class Done(val path: String) : ConvertEvent
    data class Failed(val error: UserError) : ConvertEvent
    data object Cancelled : ConvertEvent
}

interface MediaConverter {
    /**
     * [ConvertRequest.outputPath] is untouched until success: the converter writes elsewhere (or in a private cache) and,
     * on failure, cancel or exception, removes only what it wrote itself. Callers never delete the output.
     */
    fun convert(request: ConvertRequest): Flow<ConvertEvent>
    suspend fun cancel(id: Int)
}
