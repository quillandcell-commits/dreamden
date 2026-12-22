package com.quillandcell.den128.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GameOptionsTest {
    /** A typo in an option name or value would silently do nothing, so check against the core's own list. */
    @Test fun everyOptionExistsInTheCore() {
        val src = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "third_party/flycast/shell/libretro/libretro_core_options.h") }.first { it.isFile }.readText()
        for (o in GameOptions.ALL) for (c in o.choices) for ((k, v) in c.core) {
            val name = k.removePrefix("reicast")
            assertTrue("$k missing", "CORE_OPTION_NAME \"$name\"" in src)
            val at = src.indexOf("CORE_OPTION_NAME \"$name\"")
            assertTrue("$k has no value $v", "\"$v\"" in src.substring(at, minOf(src.length, at + 4500)))
        }
    }

    @Test fun roundTripAndPrecedence() {
        val picks = mapOf("res" to 3, "wide" to 1)
        assertEquals(picks, GameOptions.parse(GameOptions.encode(picks)))
        assertEquals(emptyMap<String, Int>(), GameOptions.parse("res=99;nope=1;junk"))
        val o = GameOptions.option("res")!!
        assertEquals(3, GameOptions.effective(o, picks, mapOf("res" to 0)))
        assertEquals(0, GameOptions.effective(o, emptyMap(), mapOf("res" to 0)))
        assertEquals("2560x1920", GameOptions.coreOptions(picks, emptyMap())["reicast_internal_resolution"])
    }

    @Test fun nothingGoesOnline() {
        val c = GameOptions.coreOptions(emptyMap(), emptyMap())
        for (k in listOf("emulate_bba", "upnp", "dcnet")) assertEquals("disabled", c["reicast_$k"])
    }
}
