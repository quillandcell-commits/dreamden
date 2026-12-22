package com.quillandcell.den128.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.quillandcell.den128.core.NativeBridge
import com.quillandcell.den128.core.SafVfs
import com.quillandcell.den128.data.db.AppDatabase
import com.quillandcell.den128.data.db.GameWithDiscs
import com.quillandcell.den128.domain.CoverNames
import com.quillandcell.den128.domain.CoverRank
import com.quillandcell.den128.domain.CueParser
import com.quillandcell.den128.domain.GameFormat
import com.quillandcell.den128.domain.GdiParser
import com.quillandcell.den128.domain.LaunchPlan
import com.quillandcell.den128.domain.PvrImage
import com.quillandcell.den128.domain.VirtualPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.util.zip.CRC32

/**
 * Finds a cover for every game, one at a time in the background: the picture on the disc itself
 * and, if the player said yes, a download. (Images beside the games are handled by the library
 * scan, see [LibraryRepository].) Each cover is stored once; after that nothing is fetched again.
 */
class CoverRepository(
    context: Context, private val db: AppDatabase, private val zips: ZipCache, private val scope: CoroutineScope,
) {
    private val app = context.applicationContext
    private val dao = db.library()
    private val prefs = app.getSharedPreferences("covers", Context.MODE_PRIVATE)
    private val downloader = CoverDownloader(app)
    private val names by lazy { app.assets.open("cover_names.tsv").bufferedReader().useLines { CoverNames(it) } }
    /** Not in Android's backup: every picture here can be made or fetched again. */
    private val dir = File(app.noBackupFilesDir, "covers").apply { mkdirs() }

    private val _download = MutableStateFlow(if (prefs.contains(KEY_DOWNLOAD)) prefs.getBoolean(KEY_DOWNLOAD, false) else null)
    /** null = not asked yet. */
    val download: StateFlow<Boolean?> = _download.asStateFlow()
    private val _boxArtFirst = MutableStateFlow(prefs.getBoolean("box_art_first", false))
    val boxArtFirst: StateFlow<Boolean> = _boxArtFirst.asStateFlow()
    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    private val runLock = Mutex()
    @Volatile private var again = false
    private val stored = java.util.concurrent.atomic.AtomicInteger()   // covers added since the app started

    data class Summary(val added: Int, val problem: String?)

    fun setDownload(on: Boolean) {
        prefs.edit().putBoolean(KEY_DOWNLOAD, on).apply()
        _download.value = on
        if (on) { forgetCleared(); kick() }
    }

    fun setBoxArtFirst(on: Boolean) {
        prefs.edit().putBoolean("box_art_first", on).apply()
        _boxArtFirst.value = on
        kick()
    }

    /** Looks for missing covers quietly. Cheap when there is nothing to do. */
    fun kick() {
        if (runLock.isLocked) { again = true; return }
        scope.launch(Dispatchers.IO) { runCatching { run(userAsked = false) } }
    }

    /** "Refresh covers": tries everything again, also on mobile data because the player asked. */
    suspend fun refresh(): Summary = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val before = stored.get()   // a quiet pass may be running already: what it adds counts too
        forgetCleared()
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(DISC_INFO) || it.startsWith(NOT_THERE) }.forEach { remove(it) } }.apply()
        val r = run(userAsked = true)
        r.copy(added = stored.get() - before)
    }

    /** Removes covers that were downloaded or read from discs. They stay away until Refresh covers. */
    suspend fun clear(): Int = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runLock.withLock {
            var n = 0
            val e = prefs.edit()
            for (g in dao.allGames()) {
                val f = g.game.coverPath?.let(::File) ?: continue
                if (f.name.startsWith(CoverRank.NET) || f.name.startsWith(CoverRank.DISC)) {
                    dao.setCover(g.game.id, null); f.delete(); n++
                    e.putBoolean(CLEARED + g.game.groupKey, true)
                }
            }
            e.apply()
            dir.listFiles()?.forEach { it.delete() }
            n
        }
    }

    /** One game back to its automatic cover. */
    fun forget(groupKey: String) = prefs.edit().remove(DISC_INFO + groupKey).remove(NOT_THERE + groupKey).remove(CLEARED + groupKey).apply()

    private fun forgetCleared() =
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(CLEARED) }.forEach { remove(it) } }.apply()

    private suspend fun run(userAsked: Boolean): Summary = runLock.withLock {
        _working.value = true
        var added = 0
        var problem: String? = null
        try {
            do {
                again = false
                var failures = 0
                for (g in dao.allGames()) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (prefs.getBoolean(CLEARED + g.game.groupKey, false)) continue
                    val rank = rankOf(g)
                    if (rank == CoverRank.PICKED) continue
                    val boxFirst = _boxArtFirst.value
                    val info = discInfo(g)
                    suspend fun tryDisc(): Boolean = rank > CoverRank.of(CoverRank.DISC, boxFirst) && info?.hasArt == true &&
                        runCatching { readDiscArt(g) }.getOrNull()?.let { store(g, CoverRank.DISC, it) } == true
                    suspend fun tryNet(): Boolean {
                        if (rank <= CoverRank.of(CoverRank.NET, boxFirst) || _download.value != true || failures >= 3) return false
                        val name = match(g, info) ?: return false
                        if (prefs.getString(NOT_THERE + g.game.groupKey, null) == name) return false
                        when (downloader.link()) {
                            CoverDownloader.Link.NONE -> { problem = "No internet connection."; return false }
                            CoverDownloader.Link.METERED -> if (!userAsked) return false
                            CoverDownloader.Link.WIFI -> Unit
                        }
                        val bytes = try { downloader.fetch(name) } catch (e: IOException) {
                            failures++; problem = "Some covers couldn't be downloaded. Try again later."; return false
                        }
                        val bmp = bytes?.let(::decode)
                        if (bmp == null) { prefs.edit().putString(NOT_THERE + g.game.groupKey, name).apply(); return false }
                        return store(g, CoverRank.NET, bmp)
                    }
                    if (if (boxFirst) tryNet() || tryDisc() else tryDisc() || tryNet()) { added++; stored.incrementAndGet() }
                }
            } while (again)
        } finally { _working.value = false }
        Summary(added, problem)
    }

    private fun rankOf(g: GameWithDiscs): Int {
        val f = g.game.coverPath?.takeIf { it != LibraryRepository.NO_COVER }?.let(::File)?.takeIf { it.isFile } ?: return CoverRank.NONE
        return CoverRank.of(f.name, _boxArtFirst.value)
    }

    // ---- what the disc says ----------------------------------------------------------------

    private data class Info(val code: String, val hasArt: Boolean)

    /** Remembered per file, so a disc is read once. null = can't tell (an archive, homebrew, a damaged file). */
    private fun discInfo(g: GameWithDiscs): Info? {
        val d = g.orderedDiscs.firstOrNull() ?: return null
        val path = discPath(g) ?: return null
        val stamp = "${d.sizeBytes}/${d.lastModified}/${if (path.startsWith(VirtualPaths.PREFIX)) 0 else 1}"
        prefs.getString(DISC_INFO + g.game.groupKey, null)?.split('|')?.let { p ->
            if (p.size == 3 && p[0] == stamp) return if (p[1] == "-") null else Info(p[1], p[2] == "1")
        }
        val busy = BooleanArray(1)
        NativeBridge.load()
        val r = NativeBridge.nativeDiscInfo(NativeBridge.CORE_LIB, path, busy)
        if (busy[0]) return null   // a game is being played: look again next time
        val info = r?.let { Info((it[0] as String).replace('|', ' ').ifBlank { "?" }, (it[2] as ByteArray).isNotEmpty()) }
        prefs.edit().putString(DISC_INFO + g.game.groupKey, "$stamp|${info?.code ?: "-"}|${if (info?.hasArt == true) 1 else 0}").apply()
        return info
    }

    private fun readDiscArt(g: GameWithDiscs): Bitmap? {
        val r = NativeBridge.nativeDiscInfo(NativeBridge.CORE_LIB, discPath(g) ?: return null, BooleanArray(1)) ?: return null
        val img = PvrImage.decode(r[2] as ByteArray)?.takeUnless { it.isBlank } ?: return null
        val b = Bitmap.createBitmap(img.argb, img.width, img.height, Bitmap.Config.ARGB_8888)
        // Small pictures are enlarged smoothly once, here, instead of blockily on every screen.
        return if (b.width >= 384) b else Bitmap.createScaledBitmap(b, b.width * 512 / maxOf(b.width, b.height), b.height * 512 / maxOf(b.width, b.height), true)
    }

    /** The first disc, as the core opens it. An archive only once it has been unpacked for playing. */
    private fun discPath(g: GameWithDiscs): String? {
        val d = g.orderedDiscs.firstOrNull() ?: return null
        return when (GameFormat.of(d.fileName)) {
            GameFormat.CHD, GameFormat.GDI, GameFormat.CDI, GameFormat.CUE ->
                VirtualPaths.build(g.game.folderId, d.relativePath.ifEmpty { d.fileName })
            GameFormat.ZIP, GameFormat.SEVEN_ZIP -> zips.unpacked(Uri.parse(d.documentUri), d.sizeBytes, d.lastModified)
                ?.firstOrNull { it.extension.lowercase() != "elf" }?.absolutePath
            else -> null
        }
    }

    // ---- which cover ------------------------------------------------------------------------

    private fun match(g: GameWithDiscs, info: Info?): String? {
        val files = g.orderedDiscs.map { it.relativePath.ifEmpty { it.fileName } } + listOfNotNull(g.game.playlistPath) + g.game.title
        info?.code?.let { names.byDiscCode(it, files) }?.let { return it }
        val d = g.orderedDiscs.firstOrNull() ?: return null
        val archive = GameFormat.of(d.fileName)?.isArchive == true
        if (archive) {   // the archive's own file list holds the checksums
            val inside = zips.contents(Uri.parse(d.documentUri), d.fileName.endsWith(".7z", ignoreCase = true))
            inside.firstNotNullOfOrNull { names.byChecksum(it.size, it.crc) }?.let { return it }
            names.byFileName(files + inside.map { it.name })?.let { return it }
            return null
        }
        return names.byFileName(files) ?: trackChecksum(g, d.relativePath.ifEmpty { d.fileName })
    }

    /** Last resort for an oddly named .gdi / .cue: the checksum of a track whose size is a known one. */
    private fun trackChecksum(g: GameWithDiscs, sheet: String): String? {
        val parse: (String) -> List<String> = when (GameFormat.of(sheet)) {
            GameFormat.GDI -> GdiParser::referencedFiles; GameFormat.CUE -> CueParser::referencedFiles; else -> return null
        }
        val key = DISC_SUM + g.game.groupKey
        prefs.getString(key, null)?.let { return it.ifEmpty { null } }
        fun <T> open(path: String, block: (java.io.InputStream) -> T): T? {
            val fd = SafVfs.openFd(path, false).takeIf { it >= 0 } ?: return null
            return ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.adoptFd(fd)).use(block)
        }
        val at = sheet.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val text = open(VirtualPaths.build(g.game.folderId, sheet)) { String(it.readNBytesCompat(256 * 1024)) } ?: return null
        var found: String? = null
        for (f in parse(text)) {
            val path = VirtualPaths.build(g.game.folderId, at + f)
            val size = SafVfs.stat(path)?.get(0) ?: continue
            if (!names.knowsSize(size)) continue
            val crc = open(path) { s ->
                val c = CRC32(); val buf = ByteArray(1 shl 20)
                while (true) { val n = s.read(buf); if (n < 0) break; c.update(buf, 0, n) }
                c.value
            } ?: continue
            found = names.byChecksum(size, crc)
            if (found != null) break
        }
        prefs.edit().putString(key, found ?: "").apply()
        return found
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val buf = ByteArray(max); var n = 0
        while (n < max) { val r = read(buf, n, max - n); if (r < 0) break; n += r }
        return buf.copyOf(n)
    }

    // ---- storing ----------------------------------------------------------------------------

    private fun decode(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth < 32 || o.outHeight < 32) return null
        var sample = 1
        while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= 480) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private suspend fun store(g: GameWithDiscs, kind: String, b: Bitmap): Boolean {
        val out = File(dir, "$kind${LaunchPlan.memoryCardName(g.game.groupKey).removeSuffix(LaunchPlan.CARD_SUFFIX)}_${System.currentTimeMillis()}.jpg")
        if (runCatching { out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }.isFailure) { out.delete(); return false }
        // The player may have picked a cover while this one was on its way.
        val now = dao.game(g.game.id)
        if (now == null || now.game.coverPath != g.game.coverPath) { out.delete(); again = now != null; return false }
        dao.setCover(g.game.id, out.absolutePath)
        g.game.coverPath?.takeIf { it != LibraryRepository.NO_COVER }?.let { File(it).delete() }
        return true
    }

    private companion object {
        const val KEY_DOWNLOAD = "download"
        const val DISC_INFO = "disc:"; const val DISC_SUM = "sum:"; const val NOT_THERE = "none:"; const val CLEARED = "cleared:"
    }
}
