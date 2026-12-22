package com.quillandcell.den128.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.quillandcell.den128.core.CorePaths
import com.quillandcell.den128.data.db.AppDatabase
import com.quillandcell.den128.data.db.BiosEntity
import com.quillandcell.den128.domain.BiosCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Optional system files the player adds (see [BiosCatalog]), copied into the core's folder. */
class BiosManager(context: Context, private val db: AppDatabase, private val paths: CorePaths) {
    private val resolver = context.applicationContext.contentResolver

    val imported: Flow<List<BiosEntity>> = db.bios().observeAll()

    sealed interface ImportResult {
        data class Imported(val file: BiosCatalog.SystemFile) : ImportResult
        data class Rejected(val reason: String) : ImportResult
    }

    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
        val tmp = File(paths.cache, "bios_import.tmp")
        try {
            val md = MessageDigest.getInstance("MD5")
            var size = 0L
            var head = ByteArray(0)
            val opened = resolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (size == 0L) head = buf.copyOf(minOf(n, 64))
                        size += n
                        if (size > BiosCatalog.MAX_SIZE) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
                true
            }
            if (opened != true) return@withContext ImportResult.Rejected("Couldn't read that file.")
            when (val r = BiosCatalog.identify(name, size, head)) {
                is BiosCatalog.Result.Bad -> ImportResult.Rejected(r.reason)
                is BiosCatalog.Result.Ok -> {
                    val dest = File(paths.coreData, r.file.fileName)
                    if (!tmp.renameTo(dest)) tmp.copyTo(dest, overwrite = true)
                    val md5 = md.digest().joinToString("") { "%02x".format(it) }
                    db.bios().replaceForFile(BiosEntity(md5 = md5, fileName = r.file.fileName, model = r.file.model,
                        region = r.file.kind.name, recognized = true, importedAt = System.currentTimeMillis()))
                    ImportResult.Imported(r.file)
                }
            }
        } finally {
            tmp.delete()
        }
    }

    suspend fun delete(bios: BiosEntity) = withContext(Dispatchers.IO) {
        File(paths.coreData, bios.fileName).delete()
        db.bios().delete(bios.md5)
    }
}
