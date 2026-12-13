package org.cloudea.wirelesslogistics.client.editor

import net.neoforged.fml.loading.FMLPaths
import java.nio.file.Files
import java.nio.file.Path

/**
 * Whole graphs saved as files in config/wirelesslogistics/graphs, to load them into any controller later or
 * share them with other players. The files hold the clipboard format: loading checks them just like a paste
 * (see [GraphClipboard]), a file edited by hand cannot slip anything past it.
 */
object GraphPresets {
    const val EXTENSION = ".wlgraph"
    private const val MAX_FILE = 4L * 1024 * 1024
    private const val MAX_NAME = 48

    val folder: Path get() = FMLPaths.CONFIGDIR.get().resolve("wirelesslogistics").resolve("graphs")

    /** Names of the saved graphs, alphabetically **/
    fun list(): List<String> = try {
        if (!Files.isDirectory(folder)) emptyList()
        else Files.list(folder).use { files ->
            files.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(EXTENSION) }
                .map { it.fileName.toString().removeSuffix(EXTENSION) }
                .sorted(String.CASE_INSENSITIVE_ORDER).toList()
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** A file name made only of letters, digits, spaces, '-' and '_': no paths, nothing outside the folder **/
    fun cleanName(name: String): String? =
        name.trim().filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim().take(MAX_NAME).ifEmpty { null }

    fun save(name: String, text: String): Boolean {
        val clean = cleanName(name) ?: return false
        return try {
            Files.createDirectories(folder)
            Files.writeString(file(clean), text)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun read(name: String): String? {
        val clean = cleanName(name) ?: return null
        val path = file(clean)
        return try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE) null else Files.readString(path)
        } catch (e: Exception) {
            null
        }
    }

    fun delete(name: String): Boolean {
        val clean = cleanName(name) ?: return false
        return try {
            Files.deleteIfExists(file(clean))
        } catch (e: Exception) {
            false
        }
    }

    private fun file(name: String): Path = folder.resolve(name + EXTENSION).normalize().also {
        require(it.parent == folder.normalize()) { "outside the graphs folder" }
    }
}
