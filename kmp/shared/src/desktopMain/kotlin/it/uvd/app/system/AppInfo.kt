package it.uvd.app.system

import it.uvd.app.APP_NAME
import it.uvd.app.APP_VERSION
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.VideoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Text of the "Informazioni" dialog. */
suspend fun aboutText(engine: VideoEngine, files: EngineFiles): String {
    val ytDlp = engine.version() ?: "non installato"
    val ffmpeg = withContext(Dispatchers.IO) {
        if (!Files.exists(files.ffmpeg)) "non installato"
        else try {
            val p = ProcessBuilder(files.ffmpeg.toString(), "-version").redirectErrorStream(true).start()
            val line = p.inputStream.bufferedReader().readLine().orEmpty()
            p.waitFor(5, TimeUnit.SECONDS)
            line.removePrefix("ffmpeg version ").substringBefore(' ').ifEmpty { "sconosciuta" }
        } catch (e: java.io.IOException) { "sconosciuta" }
    }
    return "$APP_NAME\nVersione $APP_VERSION\n\nMotore di download (yt-dlp): $ytDlp\nFFmpeg: $ffmpeg"
}
