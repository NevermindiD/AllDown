package it.uvd.app.system

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException

/** One running copy per data folder: an exclusive lock on `app.lock`, released by the OS if the process dies. */
class SingleInstance(dataDir: File) {
    private val file = File(dataDir.also { it.mkdirs() }, "app.lock")
    private var channel: FileChannel? = null
    private var lock: FileLock? = null

    /** True when this process now owns the lock; keep the object alive for as long as the app runs. */
    fun tryAcquire(): Boolean {
        val ch = RandomAccessFile(file, "rw").channel
        val l = try { ch.tryLock() } catch (e: OverlappingFileLockException) { null } // same JVM already holds it
        if (l == null) { ch.close(); return false }
        channel = ch; lock = l
        return true
    }

    fun release() { runCatching { lock?.release() }; runCatching { channel?.close() } }
}
