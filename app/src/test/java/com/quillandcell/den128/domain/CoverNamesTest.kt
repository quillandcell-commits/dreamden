package com.quillandcell.den128.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up games only. */
class CoverNamesTest {
    private val names = CoverNames(sequenceOf(
        "Moon Racer (USA)\tT1234N,51000\t1000:0a0b0c0d",
        "Moon Racer (Europe) (En,Fr)\tT1234D50\t1000:11111111",
        "Moon Racer (Japan)\tT1234M\t",
        "Captain's Quest, The - Deep _ Wide (USA) (Disc 1)\tT77N\t",
        "Captain's Quest, The - Deep _ Wide (USA) (Disc 2)\tT77N\t",
    ))

    @Test fun byDiscCode() {
        assertEquals("Moon Racer (USA)", names.byDiscCode("T-1234N", emptyList()))
        assertEquals("Moon Racer (USA)", names.byDiscCode("MK-51000  ", emptyList()))
        assertEquals("Moon Racer (Europe) (En,Fr)", names.byDiscCode("T1234D  50", emptyList()))
        assertEquals("Captain's Quest, The - Deep _ Wide (USA) (Disc 1)", names.byDiscCode("T-77N", emptyList()))
        assertNull(names.byDiscCode("T-0001Q", listOf("Moon Racer")))
        assertNull(names.byDiscCode("", emptyList()))
    }
    @Test fun byChecksum() {
        assertTrue(names.knowsSize(1000)); assertFalse(names.knowsSize(999))
        assertEquals("Moon Racer (USA)", names.byChecksum(1000, 0x0a0b0c0d))
        assertNull(names.byChecksum(1000, 5))
    }
    @Test fun byFileName() {
        assertEquals("Moon Racer (Japan)", names.byFileName(listOf("Racing/Moon Racer (Japan).chd")))
        assertEquals("Moon Racer (Japan)", names.byFileName(listOf("moon_racer_(J).zip")))
        assertEquals("Moon Racer (Japan)", names.byFileName(listOf("Moon Racer [J].chd")))
        assertEquals("Moon Racer (USA)", names.byFileName(listOf("MOON RACER [!].cdi")))
        assertEquals("Moon Racer (Europe) (En,Fr)", names.byFileName(listOf("Moon Racer (PAL).gdi")))
        assertEquals("Captain's Quest, The - Deep _ Wide (USA) (Disc 2)", names.byFileName(listOf("The Captains Quest - Deep & Wide (Disc 2).chd")))
        assertNull(names.byFileName(listOf("Moon Racer 2.chd", "")))
    }
    @Test fun ranks() {
        val order = listOf("Game_1.jpg", "disc_Game_1.jpg", "found_Game_1.jpg", "net_Game_1.jpg", "auto_Game_1.jpg", null)
        assertEquals(order, order.shuffled().sortedBy { CoverRank.of(it, false) })
        assertEquals(listOf("found_a", "net_a", "disc_a", "auto_a"), listOf("disc_a", "auto_a", "net_a", "found_a").sortedBy { CoverRank.of(it, true) })
    }
    @Test fun sortAndSearch() {
        data class G(val k: LibrarySort.Key)
        val a = G(LibrarySort.Key("apple", false, 5, 100, 3)); val b = G(LibrarySort.Key("Banana", false, null, 0, 9))
        val c = G(LibrarySort.Key("Cherry", true, 9, 50, 1)); val all = listOf(b, c, a)
        assertEquals(listOf(c, a, b), LibrarySort.TITLE.sort(all) { it.k })
        assertEquals(listOf(c, a, b), LibrarySort.RECENT.sort(all) { it.k })
        assertEquals(listOf(a, c, b), LibrarySort.MOST_PLAYED.sort(all) { it.k })
        assertEquals(listOf(b, a, c), LibrarySort.ADDED.sort(all) { it.k })
        assertTrue(LibrarySort.matches("Star Courier", "cour st")); assertFalse(LibrarySort.matches("Star Courier", "star x"))
        assertTrue(LibrarySort.matches("Star Courier", "  "))
    }
}
