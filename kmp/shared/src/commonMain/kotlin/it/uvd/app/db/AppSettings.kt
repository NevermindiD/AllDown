package it.uvd.app.db

import it.uvd.app.core.DEFAULT_MAX_CONCURRENT
import it.uvd.app.core.MAX_CONCURRENT_LIMIT

/** Typed view of the key-value table. Keys keep the Python names so the import is a plain copy. Null = never set. */
class AppSettings(private val dao: SettingsDao) {
    private suspend fun str(key: String) = dao.get(key)
    private suspend fun put(key: String, v: String?) = if (v == null) dao.remove(key) else dao.put(key, v)

    suspend fun downloadDir() = str("download_dir")
    suspend fun setDownloadDir(v: String?) = put("download_dir", v)
    suspend fun browser() = str("browser")
    suspend fun setBrowser(v: String?) = put("browser", v)
    suspend fun cookieFile() = str("cookie_file")
    suspend fun setCookieFile(v: String?) = put("cookie_file", v)
    suspend fun maxConcurrentDownloads(): Int =
        (str("max_concurrent_downloads")?.toIntOrNull() ?: DEFAULT_MAX_CONCURRENT).coerceIn(1, MAX_CONCURRENT_LIMIT)
    suspend fun setMaxConcurrentDownloads(v: Int) = dao.put("max_concurrent_downloads", v.toString())
    suspend fun lastEngineUpdate() = str("last_engine_update")?.toLongOrNull()
    suspend fun setLastEngineUpdate(v: Long) = dao.put("last_engine_update", v.toString())
    suspend fun converterDir() = str("converter_dir")
    suspend fun setConverterDir(v: String?) = put("converter_dir", v)
    suspend fun converterMode() = str("converter_mode")
    suspend fun setConverterMode(v: String?) = put("converter_mode", v)
    suspend fun converterFormatAudio() = str("converter_format_audio")
    suspend fun setConverterFormatAudio(v: String?) = put("converter_format_audio", v)
    suspend fun converterFormatVideo() = str("converter_format_video")
    suspend fun setConverterFormatVideo(v: String?) = put("converter_format_video", v)
    suspend fun converterAudioBitrate() = str("converter_audio_bitrate")
    suspend fun setConverterAudioBitrate(v: String?) = put("converter_audio_bitrate", v)
    suspend fun converterVideoQuality() = str("converter_video_quality")
    suspend fun setConverterVideoQuality(v: String?) = put("converter_video_quality", v)

    // "Opzioni" of Scarica. Null = never set (the default applies).
    suspend fun optEmbedInfo() = str("opt_embed_info")?.let { it == "1" }
    suspend fun setOptEmbedInfo(v: Boolean) = dao.put("opt_embed_info", if (v) "1" else "0")
    suspend fun optAudioFormat() = str("opt_audio_format")
    suspend fun setOptAudioFormat(v: String) = dao.put("opt_audio_format", v)
    /** Preferred subtitle language; null = subtitles off. */
    suspend fun optSubLang() = str("opt_sub_lang")
    suspend fun setOptSubLang(v: String?) = put("opt_sub_lang", v)
    suspend fun optLimitMBps() = str("opt_limit_mbps")?.toIntOrNull()
    suspend fun setOptLimitMBps(v: Int?) = put("opt_limit_mbps", v?.toString())
    suspend fun optClipboard() = str("opt_clipboard") == "1"
    suspend fun setOptClipboard(v: Boolean) = dao.put("opt_clipboard", if (v) "1" else "0")

    // Learned speeds (bytes/s for downloads, media-seconds per second for conversions); null = not learned yet.
    suspend fun speedDownload() = str("speed_download")?.toDoubleOrNull()
    suspend fun setSpeedDownload(v: Double) = dao.put("speed_download", v.toString())
    suspend fun speedConvertVideo() = str("speed_convert_video")?.toDoubleOrNull()
    suspend fun setSpeedConvertVideo(v: Double) = dao.put("speed_convert_video", v.toString())
    suspend fun speedConvertAudio() = str("speed_convert_audio")?.toDoubleOrNull()
    suspend fun setSpeedConvertAudio(v: Double) = dao.put("speed_convert_audio", v.toString())

    suspend fun pythonImportDone() = str("python_import_done") == "1"
    suspend fun setPythonImportDone() = dao.put("python_import_done", "1")

    companion object {
        /** The Python keys worth importing; "remember_browser" is dropped (the browser is always remembered). */
        val KEYS = listOf(
            "download_dir", "browser", "cookie_file", "max_concurrent_downloads", "converter_dir", "converter_mode",
            "converter_format_audio", "converter_format_video", "converter_audio_bitrate", "converter_video_quality",
        )
    }
}
