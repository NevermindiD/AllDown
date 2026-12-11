package it.uvd.app.engine

import it.uvd.app.core.DownloadOptions
import it.uvd.app.core.FormatKind
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/** Real network smoke: runs only when UVD_SMOKE_DIR is set (never in the normal suite). Report goes to <dir>/smoke-report.txt. */
class EngineSmokeTest {
    @Test fun installAnalyzeDownload() {
        val dir = System.getenv("UVD_SMOKE_DIR") ?: return
        runBlocking {
            val report = StringBuilder()
            val files = EngineFiles(Path.of(dir))
            val installEvents = EngineInstaller(files).install().toList()
            report.appendLine("install: " + installEvents.filter { it !is InstallEvent.Progress })
            val engine = YtDlpEngine(files)
            report.appendLine("version: ${engine.version()}")
            val url = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
            val a = engine.analyze(url)
            report.appendLine("analyze: ${a.metadata.title} / ${a.metadata.durationFormatted} / ${a.metadata.formats.size} formats / warnings=${a.warnings}")
            val out = Files.createDirectories(Path.of(dir, "out"))
            val events = engine.download(DownloadRequest(1, url, a.metadata.id, a.metadata.title, "160+139", FormatKind.VIDEO, out.toString())).toList()
            report.appendLine("download: progress events=${events.count { it is DownloadEvent.Progress }}, last=${events.last()}")
            Files.writeString(Path.of(dir, "smoke-report.txt"), report.toString())
            assertTrue(events.last() is DownloadEvent.Done, report.toString())
        }
    }

    /** Phase 12.9: MP3 with cover, and a 10 s section of the 144p video. Output is checked by hand with ffprobe. */
    @Test fun optionsAudioWithCoverAndVideoSection() {
        val dir = System.getenv("UVD_SMOKE_DIR") ?: return
        runBlocking {
            val engine = YtDlpEngine(EngineFiles(Path.of(dir)))
            val url = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
            val a = engine.analyze(url)
            val out = Files.createDirectories(Path.of(dir, "out-opts")).toString()
            val audio = engine.download(DownloadRequest(1, url, a.metadata.id, "audio", "bestaudio/best", FormatKind.AUDIO_EXTRACT, out, options = DownloadOptions())).toList()
            val clip = engine.download(DownloadRequest(2, url, a.metadata.id, "clip", "160+139", FormatKind.VIDEO, out, options = DownloadOptions(startSec = 10, endSec = 20))).toList()
            Files.writeString(Path.of(dir, "smoke-opts.txt"), listOf("audio=${audio.last()}", "clip=${clip.last()}", "subs=${a.metadata.subtitleLangs.take(5)}").joinToString(", "))
            assertTrue(audio.last() is DownloadEvent.Done && clip.last() is DownloadEvent.Done, "$audio $clip")
        }
    }
}
