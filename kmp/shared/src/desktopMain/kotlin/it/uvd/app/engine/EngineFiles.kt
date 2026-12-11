package it.uvd.app.engine

import java.nio.file.Path
import java.nio.file.Paths

enum class Os { WINDOWS, LINUX, MACOS;
    companion object {
        fun current(): Os {
            val n = System.getProperty("os.name").lowercase()
            return when { "win" in n -> WINDOWS; "mac" in n || "darwin" in n -> MACOS; else -> LINUX }
        }
    }
}

/** Where the external programs live: `<dataDir>/engine/` (user-writable, so yt-dlp can update itself). */
class EngineFiles(val dataDir: Path, val os: Os = Os.current()) {
    val dir: Path = dataDir.resolve("engine")
    private val exe = if (os == Os.WINDOWS) ".exe" else ""
    val ytDlp: Path = dir.resolve(when (os) { Os.WINDOWS -> "yt-dlp.exe"; Os.LINUX -> "yt-dlp_linux"; Os.MACOS -> "yt-dlp_macos" })
    val ffmpeg: Path = dir.resolve("ffmpeg$exe")
    val ffprobe: Path = dir.resolve("ffprobe$exe")
    val deno: Path = dir.resolve("deno$exe")

    companion object {
        /** Same folder as the Python app on Windows; keeps the pre-AllDown name on purpose so history and settings survive the rename. */
        fun defaultDataDir(os: Os = Os.current()): Path {
            val home = System.getProperty("user.home")
            return when (os) {
                Os.WINDOWS -> Paths.get(System.getenv("LOCALAPPDATA") ?: Paths.get(home, "AppData", "Local").toString(), "UniversalVideoDownloader")
                Os.MACOS -> Paths.get(home, "Library", "Application Support", "UniversalVideoDownloader")
                Os.LINUX -> Paths.get(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "UniversalVideoDownloader")
            }
        }
    }
}
