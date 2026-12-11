package it.uvd.app.system

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals

class OwnerOnlyTest {
    @Test fun privateDirIsOwnerOnlyWherePosix() {
        val root = Files.createTempDirectory("uvd-own")
        try {
            val d = createPrivateDir(root.resolve("a/b")); val f = Files.createFile(d.resolve("c.txt")); restrictFileToOwner(f)
            if (Files.getFileStore(d).supportsFileAttributeView("posix")) {
                assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(d)))
                assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(f)))
            }
        } finally { root.toFile().deleteRecursively() }
    }
}
