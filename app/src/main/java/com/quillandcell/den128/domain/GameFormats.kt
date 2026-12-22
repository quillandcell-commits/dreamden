package com.quillandcell.den128.domain

/** Disc formats the library scanner recognises. */
enum class GameFormat(val extensions: Set<String>, val isPlaylist: Boolean = false, val isCompanion: Boolean = false) {
    CHD(setOf("chd")),
    GDI(setOf("gdi")),                      // describes track files next to it
    CDI(setOf("cdi")),
    CUE(setOf("cue")),                      // describes one or more .bin tracks
    M3U(setOf("m3u"), isPlaylist = true),
    ELF(setOf("elf")),                      // homebrew programs
    TRACK(setOf("bin", "raw", "iso"), isCompanion = true),   // tracks of a .gdi / .cue: never games by themselves
    ZIP(setOf("zip")),                      // a zipped game in any format above
    SEVEN_ZIP(setOf("7z"));                 // same, for .7z archives

    val isArchive get() = this == ZIP || this == SEVEN_ZIP

    companion object {
        private val byExt = entries.flatMap { f -> f.extensions.map { it to f } }.toMap()
        fun of(fileName: String): GameFormat? = byExt[fileName.substringAfterLast('.', "").lowercase()]
    }
}
