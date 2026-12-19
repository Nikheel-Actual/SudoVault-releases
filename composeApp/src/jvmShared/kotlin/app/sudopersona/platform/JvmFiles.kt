package app.sudopersona.platform

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Reads and writes the app's small private files in [dir]. Each save writes a temporary file first, then swaps it in, so a file is never left half-written. */
internal class JvmFiles(private val dir: File) {
    init {
        dir.mkdirs()
    }

    private fun file(name: String): File {
        require(Regex("^[A-Za-z0-9._-]+$").matches(name)) { "bad file name" }
        return File(dir, name)
    }

    fun read(name: String): String? = file(name).takeIf { it.isFile }?.readText(Charsets.UTF_8)

    fun write(name: String, text: String) {
        val target = file(name)
        val tmp = File(dir, ".$name.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        restrict(tmp)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun delete(name: String) {
        file(name).delete()
    }

    /** Lets only your own user account read the file. Does nothing where the disk has no such setting. */
    private fun restrict(f: File) {
        f.setReadable(false, false)
        f.setWritable(false, false)
        f.setReadable(true, true)
        f.setWritable(true, true)
    }
}
