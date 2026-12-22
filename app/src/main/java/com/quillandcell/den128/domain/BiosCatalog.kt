package com.quillandcell.den128.domain

/**
 * System files the player may add from hardware they own. The app NEVER ships them, and the
 * console ones are optional: without them the core's built-in replacement BIOS is used.
 */
object BiosCatalog {
    enum class Kind { CONSOLE, FLASH }
    data class SystemFile(val fileName: String, val model: String, val kind: Kind)

    private val CONSOLE = SystemFile("dc_boot.bin", "Console BIOS", Kind.CONSOLE)
    private val FLASH = SystemFile("dc_flash.bin", "Console settings memory", Kind.FLASH)

    const val BOOT_SIZE = 2L * 1024 * 1024
    const val FLASH_SIZE = 128L * 1024
    const val MAX_SIZE = 4L * 1024 * 1024

    sealed interface Result {
        data class Ok(val file: SystemFile) : Result
        data class Bad(val reason: String) : Result
    }

    /** [head] = the first bytes of the file. */
    fun identify(name: String, size: Long, head: ByteArray): Result {
        val n = name.lowercase()
        if (n.endsWith(".zip") || n.endsWith(".7z")) return Result.Bad("Unzip the file first, then add dc_boot.bin.")
        if (size == BOOT_SIZE && !blank(head)) return Result.Ok(CONSOLE)
        if (size == FLASH_SIZE) return Result.Ok(FLASH)
        return Result.Bad("That isn't a system file. A console BIOS (dc_boot.bin) is exactly 2 MB.")
    }

    private fun blank(b: ByteArray) = b.isEmpty() || b.all { it == b[0] }
}
