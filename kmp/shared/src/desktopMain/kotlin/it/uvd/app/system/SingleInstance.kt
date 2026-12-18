package it.uvd.app.system

import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException

/** One running copy per data folder: an exclusive lock on `app.lock`, released by the OS if the process dies. */
class SingleInstance(dataDir: File) {
    private val file = File(dataDir.also { it.mkdirs() }, "app.lock")
    private var channel: FileChannel? = null
    private var lock: FileLock? = null
    private val portFile = File(file.parentFile, "app.port")
    private var server: ServerSocket? = null

    /** True when this process now owns the lock; keep the object alive for as long as the app runs. */
    fun tryAcquire(): Boolean {
        val ch = RandomAccessFile(file, "rw").channel
        val l = try { ch.tryLock() } catch (e: OverlappingFileLockException) { null } // same JVM already holds it
        if (l == null) { ch.close(); return false }
        channel = ch; lock = l
        return true
    }

    /**
     * Owner only: listen on loopback and call [onShow] whenever a second launch sends [TOKEN].
     * Anything else is ignored; at most a few bytes are read, nothing is ever executed.
     */
    fun listen(onShow: () -> Unit) {
        val s = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        server = s
        portFile.writeText(s.localPort.toString())
        Thread({
            while (!s.isClosed) {
                try {
                    s.accept().use { c ->
                        c.soTimeout = 1000
                        val buf = ByteArray(8)
                        val n = c.getInputStream().read(buf)
                        if (n > 0 && String(buf, 0, n, Charsets.US_ASCII).trim() == TOKEN) onShow()
                    }
                } catch (e: Exception) { if (!s.isClosed) java.util.logging.Logger.getLogger("SingleInstance").warning("signal failed: ${e.javaClass.simpleName}") }
            }
        }, "single-instance").apply { isDaemon = true; start() }
    }

    /** Second launch: ask the running copy to show its window. False means nobody answered (show the dialog instead). */
    fun signalRunning(): Boolean = try {
        val port = portFile.readText().trim().toInt()
        Socket(InetAddress.getLoopbackAddress(), port).use { it.getOutputStream().apply { write("$TOKEN\n".toByteArray()); flush() } }
        true
    } catch (e: Exception) { false } // no port file or refused: stale file, fall back

    fun release() { runCatching { server?.close() }; runCatching { portFile.delete() }; runCatching { lock?.release() }; runCatching { channel?.close() } }

    private companion object { const val TOKEN = "SHOW" }
}
