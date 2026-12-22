package com.quillandcell.den128.domain

import org.junit.Assert.*
import org.junit.Test

class FormatsTest {
    private fun f(path: String) = DiscFile(path.substringAfterLast('/'), path)

    @Test fun gdiFolderBecomesOneGameNamedAfterItsFolder() {
        val g = DiscGrouping.group(listOf("Crystal Quest/disc.gdi", "Crystal Quest/track01.bin", "Crystal Quest/track02.raw",
            "Star Saga/disc.gdi", "Star Saga/track01.bin").map(::f))
        assertEquals(listOf("Crystal Quest", "Star Saga"), g.map { it.title })
        assertEquals("Crystal Quest/disc.gdi", g[0].discs.single().relativePath)
    }

    @Test fun multiDiscGdiFoldersCollapse() {
        val g = DiscGrouping.group(listOf("Saga (Disc 1)/disc.gdi", "Saga (Disc 2)/disc.gdi").map(::f))
        assertEquals(1, g.size); assertEquals(2, g[0].discCount); assertEquals("Saga", g[0].title)
    }

    @Test fun cueBesideGdiIsHidden() {
        val g = DiscGrouping.group(listOf("A Game/A Game.gdi", "A Game/A Game.cue", "A Game/t1.bin").map(::f))
        assertEquals("A Game.gdi", g.single().discs.single().fileName)
    }

    @Test fun everySupportedFormatIsRecognised() {
        for (e in listOf("gdi", "cdi", "chd", "cue", "m3u", "elf", "zip", "7z", "CDI", "7Z")) assertNotNull(e, GameFormat.of("Game.$e"))
        // tracks are parts of a disc, never games; arcade cartridge lists aren't supported
        assertTrue(GameFormat.of("track01.bin")!!.isCompanion); assertNull(GameFormat.of("game.lst")); assertNull(GameFormat.of("notes.txt"))
        val g = DiscGrouping.group(listOf("a.cdi", "b.chd", "c.cue", "c.bin", "d.elf", "e.zip", "f.7z", "g/g.gdi", "g/track01.bin").map(::f))
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g"), g.map { it.title })
    }

    @Test fun playlistFindsSameNamedDiscsInTheirOwnFolders() {
        val g = DiscGrouping.group(listOf("S/One/disc.gdi", "S/Two/disc.gdi", "S/Saga.m3u").map(::f)) { "One/disc.gdi\r\nTwo\\disc.gdi\r\n" }
        assertEquals(listOf("S/One/disc.gdi", "S/Two/disc.gdi"), g.single().discs.map { it.relativePath })
    }

    @Test fun playlistOfZippedDiscs() {
        val g = DiscGrouping.group(listOf("X1.zip", "X2.7z", "X.m3u").map(::f)) { "X1.zip\nX2.7z\n" }
        assertEquals(2, g.single().discCount)
    }

    @Test fun playlistWins() {
        val g = DiscGrouping.group(listOf("X (Disc 1).chd", "X (Disc 2).chd", "X.m3u").map(::f)) { if (it.fileName == "X.m3u") "X (Disc 1).chd\nX (Disc 2).chd\n" else null }
        assertEquals(1, g.size); assertNotNull(g[0].playlist); assertEquals(2, g[0].discCount)
    }

    @Test fun gdiParser() = assertEquals(listOf("track01.bin", "track 03.bin"),
        GdiParser.referencedFiles("3\n1 0 4 2352 track01.bin 0\n2 756 0 2352 \"track 03.bin\" 0\n"))

    @Test fun zipContents() {
        assertTrue(ZipContents.hasDisc(listOf("a/readme.txt", "a/disc.gdi")))
        assertFalse(ZipContents.hasDisc(listOf("epr-1.ic22", "mpr-2.ic1")))
        assertTrue(ZipContents.hasDisc(listOf("prog.ELF"))); assertEquals(listOf("g/disc.gdi"), ZipContents.pickPlayable(listOf("g/track01.bin", "g/disc.gdi", "g/x.cue")))
        assertEquals(listOf("S (Disc 1).cdi", "S (Disc 2).cdi"), ZipContents.pickPlayable(listOf("S (Disc 2).cdi", "S (Disc 1).cdi")))
        assertNull(ZipContents.safeName("../evil.gdi")); assertNull(ZipContents.safeName("/a/../../x.bin")); assertNull(ZipContents.safeName("notes.txt"))
    }

    @Test fun cheats() {
        fun ok(t: String) = (CheatCode.parse(t) as CheatCode.Parsed.Ok).code
        assertEquals("02123456+0000270F", ok("02123456 0000270f"))
        assertEquals("02123456+0000270F", ok("021234560000270F"))
        assertEquals("02123456+00000063", ok("02123456 63"))
        assertTrue(CheatCode.parse("hello") is CheatCode.Parsed.Bad)
        assertTrue(CheatCode.parse("02123456") is CheatCode.Parsed.Bad)
        assertEquals("02123456 0000270F\n02123458 00000001", CheatCode.pretty("02123456+0000270F+02123458+00000001"))
    }

    private fun card() = ByteArray(MemoryCardFormat.CARD_SIZE).also { b ->
        for (i in 0 until 16) b[255 * 512 + i] = 0x55
        b[255 * 512 + 0x46] = 254.toByte(); b[3] = 7
    }

    @Test fun memoryCards() {
        assertArrayEquals(card(), MemoryCardFormat.extract(card()))
        val c = card(); val dcm = ByteArray(c.size) { c[(it and 3.inv()) + 3 - (it and 3)] }
        assertArrayEquals(c, MemoryCardFormat.extract(dcm))
        assertNull(MemoryCardFormat.extract(ByteArray(MemoryCardFormat.CARD_SIZE)))
        assertNull(MemoryCardFormat.extract(ByteArray(10)))
    }

    @Test fun cardMatching() {
        val games = listOf(MemoryCardMatcher.Game("legend", listOf("Legend of X (USA)")), MemoryCardMatcher.Game("racer", listOf("Racer 2")))
        val r = MemoryCardMatcher.match(listOf("Legend of X (USA).A1.bin", "Legend of X (USA).B1.bin", "Racer 2.vmu", "readme.txt", "Other.bin"), games)
        assertEquals(mapOf("Legend of X (USA).A1.bin" to "legend", "Racer 2.vmu" to "racer"), r.matches)
        assertEquals(listOf("Legend of X (USA).B1.bin"), r.slot2); assertEquals(listOf("Other.bin"), r.unmatched)
    }

    @Test fun backupNames() {
        assertEquals(BackupFormat.Kind.CARD, BackupFormat.classify("memcards/crystal_quest.A1.bin"))
        assertEquals(BackupFormat.Kind.STATE, BackupFormat.classify("states/crystal_quest/slot3.state"))
        assertNull(BackupFormat.classify("memcards/../x.A1.bin")); assertNull(BackupFormat.classify("memcards/x.A1.bin.exe"))
    }

    @Test fun launchPlan() {
        assertEquals("saga_usa.A1.bin", LaunchPlan.memoryCardName("saga (usa)"))
        val p = LaunchPlan.plan(4, listOf(LaunchPlan.Disc(1, "S/a.gdi"), LaunchPlan.Disc(2, "S/b.gdi")), null, "/c/x.m3u")
        assertEquals("/c/x.m3u", p.corePath); assertTrue("/saf/4/S/b.gdi" in p.generatedPlaylist!!)
    }

    @Test fun systemFiles() {
        val pk = byteArrayOf(0x50, 0x4B, 3, 4); val data = byteArrayOf(1, 2, 3)
        assertEquals("dc_boot.bin", (BiosCatalog.identify("my bios.bin", BiosCatalog.BOOT_SIZE, data) as BiosCatalog.Result.Ok).file.fileName)
        assertTrue(BiosCatalog.identify("game.zip", 9, pk) is BiosCatalog.Result.Bad)
        assertTrue(BiosCatalog.identify("x.bin", 77, data) is BiosCatalog.Result.Bad)
    }
}
