package com.quillandcell.den128.data

import android.content.Context
import android.net.Uri
import com.quillandcell.den128.domain.ZipContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Zipped games: the core can't read inside a .zip, so the disc images are unzipped once into
 * app storage and kept for instant relaunches. The cache has a size limit; the games played
 * longest ago are removed first. It lives in the app's cache dir, so Android may also clear it
 * when storage runs low (the game is simply unzipped again next time).
 */
class ZipCache(context: Context) {
    private val app = context.applicationContext
    val root = File(app.cacheDir, "unzipped").apply { mkdirs() }
    private val prefs = app.getSharedPreferences("zipcache", Context.MODE_PRIVATE)
    private val _limitGb = MutableStateFlow(prefs.getInt("limit_gb", 8))
    val limitGb: StateFlow<Int> = _limitGb.asStateFlow()
    private val lock = Mutex()

    fun setLimitGb(gb: Int) { _limitGb.value = gb; prefs.edit().putInt("limit_gb", gb).apply() }

    fun usedBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    suspend fun clear() = lock.withLock { withContext(Dispatchers.IO) { root.listFiles()?.forEach { it.deleteRecursively() } } }

    class UnzipError(message: String) : IOException(message)

    /**
     * The bootable disc file(s) of a zipped game, unzipping it first if needed.
     * @param onProgress 0..1 while unzipping (not called for a cached game)
     * @param cancelled polled while unzipping; true aborts and removes the partial files
     * @param protect cache keys that must not be evicted to make room ([keyFor] of the game's
     *   other zipped discs, so unzipping disc 4 can't remove disc 1 of the same launch)
     */
    suspend fun open(
        zip: Uri, sizeBytes: Long, lastModified: Long,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean,
        protect: Set<String> = emptySet(),
        sevenZip: Boolean = false,
    ): List<File> = lock.withLock {
        withContext(Dispatchers.IO) {
            val key = keyFor(zip, sizeBytes, lastModified)
            val dir = File(root, key)
            val marker = File(dir, MARKER)
            if (marker.isFile) {
                val files = marker.readLines().filter { it.isNotBlank() }.map { File(dir, it) }
                if (files.isNotEmpty() && files.all { it.isFile }) {
                    marker.setLastModified(System.currentTimeMillis())   // most recently played
                    return@withContext files
                }
            }
            dir.deleteRecursively()
            makeRoom(needed = estimate(sizeBytes), keep = protect + key)
            val free = root.usableSpace
            if (free < estimate(sizeBytes) + 100L * MB) {
                throw UnzipError("Not enough free space to unzip this game (needs about ${gb(estimate(sizeBytes))} GB, " +
                    "${gb(free)} GB free). Free some space, or convert the game to CHD so it doesn't need unzipping.")
            }
            val partial = File(root, "$key.partial").apply { deleteRecursively(); mkdirs() }
            try {
                val names = if (sevenZip) un7z(zip, partial, onProgress, cancelled) else try {
                    unzip(zip, partial, sizeBytes, Charsets.UTF_8, onProgress, cancelled)
                } catch (e: IllegalArgumentException) {   // old zips with non-UTF-8 file names
                    partial.deleteRecursively(); partial.mkdirs()
                    unzip(zip, partial, sizeBytes, Charsets.ISO_8859_1, onProgress, cancelled)
                }
                val boot = ZipContents.pickPlayable(names)
                if (boot.isEmpty()) throw UnzipError("This archive doesn't contain a disc image (.gdi, .cdi, .chd or .cue/.bin) or an .elf program.")
                File(partial, MARKER).writeText(boot.joinToString("\n"))
                if (!partial.renameTo(dir)) throw UnzipError("Couldn't finish unzipping this game.")
                boot.map { File(dir, it) }
            } catch (e: Throwable) {
                partial.deleteRecursively()
                throw when (e) {
                    is UnzipError, is kotlinx.coroutines.CancellationException -> e
                    is org.apache.commons.compress.PasswordRequiredException ->
                        UnzipError("This 7z file is password-protected. Extract it on a PC, or re-compress it without a password.")
                    is org.apache.commons.compress.MemoryLimitException ->
                        UnzipError("This 7z file was compressed with settings that need too much memory to unpack on a " +
                            "phone. Re-compress it with normal settings, or convert the game to CHD.")
                    is ZipException -> UnzipError(
                        if (e.message?.contains("encrypted", ignoreCase = true) == true)
                            "This zip file is password-protected. Extract it on a PC, or re-zip it without a password."
                        else if (e.message?.contains("compression method", ignoreCase = true) == true)
                            "This zip uses a compression method Android can't open (often Deflate64 from Windows). " +
                                "Re-zip it with standard compression, or convert the game to CHD."
                        else "This zip file is damaged or incomplete.")
                    is IOException -> UnzipError(when {
                        e.message?.contains("ENOSPC") == true -> "The phone ran out of space while unzipping."
                        sevenZip && e.message?.contains("Unsupported", ignoreCase = true) == true ->
                            "This 7z file uses a compression method 128-Bit Den can't unpack. Re-compress it with standard " +
                                "LZMA2, or convert the game to CHD."
                        sevenZip -> "This 7z file is damaged or incomplete."
                        else -> "Couldn't read the zip file."
                    })
                    else -> e
                }
            }
        }
    }

    /** The game's boot files if this archive is unpacked right now, else null. Doesn't count as playing it. */
    fun unpacked(archive: Uri, sizeBytes: Long, lastModified: Long): List<File>? {
        val dir = File(root, keyFor(archive, sizeBytes, lastModified))
        val marker = File(dir, MARKER).takeIf { it.isFile } ?: return null
        return runCatching { marker.readLines().filter { it.isNotBlank() }.map { File(dir, it) }.filter { it.isFile } }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    data class Inside(val name: String, val size: Long, val crc: Long)

    /** Names, sizes and checksums from the archive's own file list; nothing is unpacked. Blocking. */
    fun contents(archive: Uri, sevenZip: Boolean): List<Inside> = runCatching {
        app.contentResolver.openFileDescriptor(archive, "r")!!.use { fd ->
            java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                if (sevenZip) org.apache.commons.compress.archivers.sevenz.SevenZFile.builder().setSeekableByteChannel(ch)
                    .setMaxMemoryLimitKb(MAX_7Z_MEMORY_KB).get().use { sz ->
                        sz.entries.filter { !it.isDirectory && it.name != null }.map { Inside(it.name, it.size, if (it.hasCrc) it.crcValue else -1) } }
                else org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(ch).get()
                    .use { z -> z.entries.asSequence().filter { !it.isDirectory }.map { Inside(it.name, it.size, it.crc) }.toList() }
            }
        }
    }.getOrDefault(emptyList()).filter { ZipContents.safeName(it.name) != null }

    /**
     * True if the archive holds a game (the library skips archives that don't).
     * Reads only the archive's file list, so it is quick even for big files. Blocking.
     */
    fun holdsDisc(archive: Uri, sevenZip: Boolean): Boolean =
        try {
            if (sevenZip) app.contentResolver.openFileDescriptor(archive, "r")!!.use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                    org.apache.commons.compress.archivers.sevenz.SevenZFile.builder().setSeekableByteChannel(ch)
                        .setMaxMemoryLimitKb(MAX_7Z_MEMORY_KB).get().use { sz -> ZipContents.hasDisc(sz.entries.map { it.name }) }
                }
            } else app.contentResolver.openFileDescriptor(archive, "r")!!.use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                    org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(ch).get()
                        .use { z -> ZipContents.hasDisc(z.entries.asSequence().map { it.name }.toList()) }
                }
            }
        } catch (e: Exception) {
            true   // damaged or unusual archive: the unzip step explains what's wrong
        }

    /** Streams the disc images out of the zip into [into]. Returns their relative paths. */
    private fun unzip(
        zip: Uri, into: File, sizeBytes: Long, charset: java.nio.charset.Charset,
        onProgress: (Float) -> Unit, cancelled: () -> Boolean,
    ): List<String> {
        val out = ArrayList<String>()
        val base = into.canonicalFile
        var total = 0L
        var lastReport = -1
        val input = app.contentResolver.openInputStream(zip) ?: throw UnzipError("Couldn't open the zip file.")
        val counting = Counting(input.buffered(256 * 1024))
        ZipInputStream(counting, charset).use { z ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val name = ZipContents.safeName(e.name) ?: continue
                val dest = File(base, name).canonicalFile
                if (!dest.path.startsWith(base.path + File.separator)) continue
                dest.parentFile?.mkdirs()
                var size = 0L
                dest.outputStream().buffered(256 * 1024).use { o ->
                    while (true) {
                        if (cancelled()) throw kotlinx.coroutines.CancellationException("unzip cancelled")
                        val n = z.read(buf)
                        if (n < 0) break
                        size += n; total += n
                        if (size > MAX_ENTRY) throw UnzipError("A file in this zip is too large to be a disc.")
                        if (total > MAX_TOTAL) throw UnzipError("This zip is too large to be one game.")
                        o.write(buf, 0, n)
                        if (sizeBytes > 0) {
                            val pct = ((counting.count * 100) / sizeBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReport) { lastReport = pct; onProgress(pct / 100f) }
                        }
                    }
                }
                out += name
                if (out.size > MAX_FILES) throw UnzipError("This zip holds too many files to be a game.")
            }
        }
        return out
    }

    /**
     * .7z: needs random access, so it reads through a file descriptor rather than a stream.
     * The decoder's memory is capped: archives made with huge dictionaries ("ultra" settings)
     * are refused with a clear message instead of crashing the app.
     */
    private fun un7z(archive: Uri, into: File, onProgress: (Float) -> Unit, cancelled: () -> Boolean): List<String> {
        val out = ArrayList<String>()
        val base = into.canonicalFile
        val pfd = app.contentResolver.openFileDescriptor(archive, "r") ?: throw UnzipError("Couldn't open the 7z file.")
        pfd.use { fd ->
            java.io.FileInputStream(fd.fileDescriptor).channel.use { ch ->
                org.apache.commons.compress.archivers.sevenz.SevenZFile.builder()
                    .setSeekableByteChannel(ch)
                    .setMaxMemoryLimitKb(MAX_7Z_MEMORY_KB)
                    .get().use { sz ->
                        val wanted = sz.entries.filter { !it.isDirectory && it.hasStream() && ZipContents.safeName(it.name.replace('\\', '/')) != null }
                        val totalBytes = wanted.sumOf { it.size }.coerceAtLeast(1)
                        var written = 0L
                        var lastReport = -1
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val e = sz.nextEntry ?: break
                            if (e.isDirectory || !e.hasStream()) continue
                            val name = ZipContents.safeName(e.name.replace('\\', '/')) ?: continue   // some tools store Windows separators
                            if (e.size > MAX_ENTRY) throw UnzipError("A file in this archive is too large to be a disc.")
                            val dest = File(base, name).canonicalFile
                            if (!dest.path.startsWith(base.path + File.separator)) continue
                            dest.parentFile?.mkdirs()
                            var size = 0L
                            dest.outputStream().buffered(256 * 1024).use { o ->
                                while (true) {
                                    if (cancelled()) throw kotlinx.coroutines.CancellationException("unzip cancelled")
                                    val n = sz.read(buf)
                                    if (n < 0) break
                                    size += n; written += n
                                    if (size > MAX_ENTRY) throw UnzipError("A file in this archive is too large to be a disc.")
                                    if (written > MAX_TOTAL) throw UnzipError("This archive is too large to be one game.")
                                    o.write(buf, 0, n)
                                    val pct = ((written * 100) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastReport) { lastReport = pct; onProgress(pct / 100f) }
                                }
                            }
                            out += name
                            if (out.size > MAX_FILES) throw UnzipError("This archive holds too many files to be a game.")
                        }
                    }
            }
        }
        return out
    }

    /** Removes least-recently-played games until [needed] more bytes fit under the limit. */
    private fun makeRoom(needed: Long, keep: Set<String>) {
        val limit = _limitGb.value * GB
        val games = root.listFiles { f -> f.isDirectory && f.name !in keep && !f.name.endsWith(".partial") }.orEmpty()
            .map { d -> Triple(d, File(d, MARKER).lastModified(), d.walkTopDown().filter { it.isFile }.sumOf { it.length() }) }
            .sortedBy { it.second }
        var used = games.sumOf { it.third }
        // stale partials from a crash
        root.listFiles { f -> f.name.endsWith(".partial") }?.forEach { it.deleteRecursively() }
        for ((d, _, size) in games) {
            if (used + needed <= limit && root.usableSpace > needed + 200L * MB) break
            d.deleteRecursively(); used -= size
        }
    }

    private fun estimate(zipSize: Long) = (zipSize * 1.6).toLong().coerceAtLeast(64L * MB)

    fun keyFor(uri: Uri, size: Long, modified: Long): String {
        val d = MessageDigest.getInstance("SHA-1").digest("$uri|$size|$modified".toByteArray())
        return d.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun gb(b: Long) = "%.1f".format(b / GB.toDouble())

    private class Counting(input: InputStream) : FilterInputStream(input) {
        var count = 0L
        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
        override fun skip(n: Long): Long = super.skip(n).also { count += it }
    }

    companion object {
        private const val MARKER = ".boot"
        private const val MB = 1024L * 1024
        private const val GB = 1024L * MB
        private const val MAX_ENTRY = 2560L * MB    // a GD-ROM holds up to ~1.2 GB
        private const val MAX_TOTAL = 8L * GB       // several discs in one zip
        private const val MAX_FILES = 5000
        private const val MAX_7Z_MEMORY_KB = 192 * 1024   // LZMA dictionary cap: normal 7z settings use far less
    }
}
