package it.uvd.app.engine

import java.io.File

/** Stand-in for yt-dlp/ffmpeg: args = mode, pidFile, then the engine's own arguments. Run with `java -cp <test classpath>`. */
object FakeYtDlp {
    const val INFO_JSON = """{"id":"abc123","title":"Fake Clip","duration":12.5,"uploader":"Tester","formats":[
      {"format_id":"sb0","ext":"mhtml","vcodec":"none","acodec":"none","format_note":"storyboard","height":27},
      {"format_id":"160","ext":"mp4","vcodec":"avc1.4d400c","acodec":"none","height":144,"width":256,"fps":30,"tbr":100.0,"filesize":4541422},
      {"format_id":"139","ext":"m4a","vcodec":"none","acodec":"mp4a.40.5","abr":48,"tbr":48.0},
      {"format_id":"18","ext":"mp4","vcodec":"avc1.42001E","acodec":"mp4a.40.2","height":360,"width":640,"fps":30,"tbr":500.0}]}"""

    @JvmStatic
    fun main(args: Array<String>) {
        val mode = args[0]
        val pidFile = args[1].takeIf { it != "-" }?.let { File(it) }
        val rest = args.drop(2)
        when (mode) {
            "analyze" -> { System.err.println("WARNING: [youtube] No supported JavaScript runtime could be found."); println(INFO_JSON) }
            "version" -> println("2026.12.06")
            "download", "downloadUnicode" -> {
                var out = rest[rest.indexOf("-o") + 1].replace("%(ext)s", "mp4").replace("%%", "%")
                if (mode == "downloadUnicode") out = out.replace("Fake Clip", "Fake \u2661\uD83D\uDE00 Clip") // args stay ASCII: the OS code page may mangle them
                val shown = out.map { if (it.code > 127) ' ' else it }.joinToString("") // Windows yt-dlp stdout drops such characters
                File(out).writeText("media")
                println("[info] Writing video subtitles to: x.en.vtt")
                println("[download] Destination: x.en.vtt"); println(" 30.0%|NA|NA"); println("100.0%|NA|NA")
                println("[download] Destination: x.f137.mp4")
                println("  0.0%|1.00MiB/s|00:10"); println(" 50.0%|2.00MiB/s|00:05"); println("  2.0%|1.00MiB/s|00:05"); println("100.0%|NA|NA")
                println("[download] Destination: x.f140.m4a")
                println("  0.0%|1.00MiB/s|00:01"); println("100.0%|NA|NA")
                println("[Merger] Merging formats into \"$out\"")
                println(shown)
                rest.indexOf("--print-to-file").takeIf { it >= 0 }?.let { File(rest[it + 2]).appendText(out + "\n") }
            }
            "noPath" -> println("100.0%|NA|NA") // exits 0 but never writes the --print-to-file file
            "analyzeNothing" -> { println("null"); System.err.println("WARNING: [telegram:embed] Extractor telegram:embed returned nothing; please report this issue") } // real yt-dlp prints "null" and exits 0
            "failSilent" -> System.exit(3)
            "fail" -> { if ("-o" in rest) writeLeftovers(rest); System.err.println("ERROR: [youtube] abc123: Video unavailable"); System.exit(1) }
            "hang" -> {
                val child = ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-cp", System.getProperty("java.class.path"),
                    FakeYtDlp::class.java.name, "sleep", "-").start()
                pidFile!!.writeText("${ProcessHandle.current().pid()}\n${child.pid()}")
                writeLeftovers(rest)
                println("  1.0%|1.00MiB/s|00:99"); System.out.flush()
                Thread.sleep(60_000)
            }
            "sleep" -> Thread.sleep(60_000)
            "ffmpeg" -> {
                println("out_time_us=5000000"); println("progress=continue"); println("out_time_us=10000000"); println("progress=end")
                File(rest.last()).writeText("converted")
            }
        }
    }

    /** Cover, subtitles and a partial file, named like yt-dlp names them beside the -o template. */
    private fun writeLeftovers(rest: List<String>) {
        val stem = rest[rest.indexOf("-o") + 1].removeSuffix(".%(ext)s").replace("%%", "%")
        LEFTOVERS.forEach { File(stem + it).writeText("x") }
    }

    val LEFTOVERS = listOf(".webp", ".en.srt", ".en.vtt.part", ".f137.mp4.part")
}
