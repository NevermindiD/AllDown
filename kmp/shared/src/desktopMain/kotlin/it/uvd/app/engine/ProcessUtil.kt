package it.uvd.app.engine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.logging.Logger

/** Starts a process from an argument list (never a shell string), stdin closed, Python output forced to UTF-8. */
internal fun startProcess(command: List<String>): Process {
    val pb = ProcessBuilder(command)
    pb.environment()["PYTHONUTF8"] = "1"
    pb.environment()["PYTHONIOENCODING"] = "utf-8"
    return pb.start().also { it.outputStream.close() }
}

/** yt-dlp.exe is a bootloader with a child: killing only the parent leaves the download running (spike 10.2). */
internal fun killTree(p: Process) {
    val children = p.descendants().toList()
    children.forEach { it.destroyForcibly() }
    p.destroyForcibly()
    p.waitFor()
    // the children may still hold files open: wait for them too, but never hang on one
    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
    for (child in children) {
        try { child.onExit().get((end - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS) }
        catch (e: TimeoutException) { Logger.getLogger("ProcessUtil").warning("process ${child.pid()} is still running after being killed") }
    }
}

/** Running processes by task id, and which ones the user asked to stop. */
internal class ProcessRegistry {
    private val running = ConcurrentHashMap<Int, Process>()
    private val cancelled = ConcurrentHashMap.newKeySet<Int>()

    fun add(id: Int, p: Process) { running[id] = p }
    fun remove(id: Int) { running.remove(id) }
    fun wasCancelled(id: Int): Boolean = cancelled.remove(id)

    fun cancel(id: Int) {
        val p = running[id] ?: return
        cancelled.add(id)
        killTree(p)
    }
}

/** Keeps only the tail of a process's error output (enough for the error message). */
internal class TailBuffer(private val max: Int = 8000) {
    private val sb = StringBuilder()
    @Synchronized fun addLine(line: String) {
        sb.append(line).append('\n')
        if (sb.length > max) sb.delete(0, sb.length - max)
    }
    @Synchronized override fun toString() = sb.toString().trim()
}
