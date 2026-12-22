package com.quillandcell.den128.data

import android.content.Context
import android.net.Uri
import com.quillandcell.den128.core.CorePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/**
 * HD texture packs the player already has: a .zip holding a folder named after the game's product
 * code with .png / .jpg files inside. Unpacked into the core's textures folder; nothing is downloaded.
 */
class TexturePacks(context: Context, private val paths: CorePaths) {
    private val resolver = context.applicationContext.contentResolver

    fun installed(): List<String> = paths.textures.listFiles { f -> f.isDirectory }.orEmpty().map { it.name }.sorted()

    fun remove(name: String) { if ('/' !in name && name.isNotBlank() && name != "..") File(paths.textures, name).deleteRecursively() }

    /** Returns the game folders added. */
    suspend fun add(zip: Uri): Result<Set<String>> = withContext(Dispatchers.IO) {
        runCatching {
            // Unpacked beside the real folder first, so a bad or half-read zip changes nothing.
            val target = paths.textures.canonicalFile
            val base = File(target.path + ".partial").apply { deleteRecursively(); mkdirs() }.canonicalFile
            try {
                val added = LinkedHashSet<String>()
                var total = 0L
                var files = 0
                val buf = ByteArray(128 * 1024)
                ZipInputStream((resolver.openInputStream(zip) ?: error("Couldn't open that file.")).buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (e.isDirectory) continue
                        // Only the picture and its own folder matter: "Pack/T1234M/abc.png" -> "T1234M/abc.png".
                        val parts = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
                        if (parts.size < 2 || parts.last().substringAfterLast('.').lowercase() !in setOf("png", "jpg", "jpeg")) continue
                        if (parts.any { it == "__MACOSX" } || parts.last().startsWith("._")) continue   // Mac leftovers
                        require(++files <= MAX_FILES) { "This texture pack holds too many files." }
                        val game = parts[parts.size - 2]
                        val out = File(File(base, game), parts.last()).canonicalFile
                        if (!out.path.startsWith(base.path + File.separator)) continue
                        out.parentFile!!.mkdirs()
                        out.outputStream().use { o ->
                            while (true) {
                                val n = z.read(buf)
                                if (n < 0) break
                                total += n
                                require(total < MAX_BYTES && base.usableSpace > 200L * 1024 * 1024) { "Not enough free space for this texture pack." }
                                o.write(buf, 0, n)
                            }
                        }
                        added += game
                    }
                }
                require(added.isNotEmpty()) { "No textures found. The .zip should hold a folder named after the game's product code with .png files in it." }
                for (f in base.walkTopDown().filter { it.isFile }) {
                    val dest = File(target, f.relativeTo(base).path)
                    dest.parentFile!!.mkdirs()
                    if (!f.renameTo(dest)) f.copyTo(dest, overwrite = true)
                }
                added
            } finally { base.deleteRecursively() }
        }
    }

    private companion object { const val MAX_BYTES = 8L * 1024 * 1024 * 1024; const val MAX_FILES = 200_000 }
}
