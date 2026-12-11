package it.uvd.app.system

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** Creates [dir] (and parents) and, where the filesystem has POSIX permissions, limits it to the owner (rwx------). No-op elsewhere (Windows). */
fun createPrivateDir(dir: Path): Path = Files.createDirectories(dir).also { restrictToOwner(it, "rwx------") }

/** Limits a file to the owner (rw-------) where POSIX permissions exist. */
fun restrictFileToOwner(file: Path) = restrictToOwner(file, "rw-------")

private fun restrictToOwner(p: Path, perms: String) {
    try { Files.setPosixFilePermissions(p, PosixFilePermissions.fromString(perms)) } catch (_: UnsupportedOperationException) { /* Windows: per-user folder already */ }
}
