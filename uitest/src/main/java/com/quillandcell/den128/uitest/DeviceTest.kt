package com.quillandcell.den128.uitest

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/**
 * Drives the installed app the way a player would, with the original demo discs only (build_helper.bat
 * copies tools/demos to the emulator's Download/DenDemos). Writes screenshots and report.txt.
 */
@RunWith(AndroidJUnit4::class)
class DeviceTest : Driver() {
    @Test fun library() {
        d.setOrientationNatural()
        step("first start and the cover question") {
            launch(); text("Download cover art for your games?", 20000); shot("cover_question"); text("Yes").click()
            text("Add game folder", 20000); shot("home_first")
            launch(); text("Add game folder"); check(d.findObject(By.text("No thanks")) == null) { "asked twice" }
        }
        assertTrue("the app didn't open, see report.txt", failures == 0)
        step("add folder") {
            addFolder("DenDemos")
            log("     " + d.findObject(By.text(Pattern.compile("[0-9]+ games ready"))).text); shot("home_games")
        }
        step("library list") {
            openLibrary(); Thread.sleep(1500); shot("library")
            d.wait(Until.hasObject(By.text(GAMES[0])), 5000)
            for (t in GAMES) tile(t)
            check(d.findObject(By.textStartsWith("Not A Game")) == null) { "an archive without a game was listed" }
            launch()
        }
        step("grid and list") {
            openLibrary(); Thread.sleep(2000); d.findObject(By.desc("Show as grid"))?.let { it.click(); Thread.sleep(1000) }; shot("grid")
            desc("Show as list").click(); Thread.sleep(1500); shot("list"); text("CHD · Not played yet")
            launch(); openLibrary(); desc("Show as grid", 5000)   // remembered
        }
        step("search") {
            val box = d.findObject(By.clazz("android.widget.EditText")); box.text = "cour st"; Thread.sleep(1200); shot("search")
            check(gone("Little Harbor") && d.findObject(By.text("Star Courier")) != null)
            d.findObject(By.clazz("android.widget.EditText")).text = "zzz"; d.wait(Until.findObject(By.textStartsWith("No games match")), 4000) ?: error("no empty message")
            desc("Clear search").click(); text("CDI Test")
            desc("Show as grid").click(); Thread.sleep(800)
        }
        step("set and reset a cover") {
            openLibrary(); tile("CDI Test").longClick(); text("Set cover…"); check(d.findObject(By.text("Reset cover")) == null) { "already has a cover" }
            text("Set cover…").click(); Thread.sleep(3000); shot("picker")
            if (d.findObject(By.textContains("Star Courier")) == null) {
                (d.findObject(By.desc("Show roots")) ?: error("no roots button")).click(); Thread.sleep(1200); d.findObjects(By.text("Downloads")).last().click(); Thread.sleep(2000)
                for (f in listOf("DenDemos", "format-tests", "covers")) { text(f).click(); Thread.sleep(1200) }
            }
            (d.findObject(By.textContains("Star Courier")) ?: d.findObject(By.res(Pattern.compile(".*documentsui:id/(icon_thumb|thumbnail|item_root)"))) ?: error("no picture")).click(); text("Reset cover", 10000); Thread.sleep(800); shot("cover_set")
            text("Reset cover").click(); check(d.wait(Until.gone(By.text("Reset cover")), 10000)) { "cover still there" }; d.pressBack()
        }
        step("cover on the disc and beside the game") {
            for (g in listOf("Little Harbor", "Star Courier")) { openLibrary(); tile(g).longClick(); text("Reset cover"); d.pressBack(); Thread.sleep(800) }
            openLibrary(); tile("Playlist Test").longClick(); text("Set cover…"); check(d.findObject(By.text("Reset cover")) == null); d.pressBack(); Thread.sleep(800)
        }
        step("cover download") {   // no pictures are taken in this step
            openLibrary(); addFolder("DenOnline", button = "Add folder", done = "Found 1 game."); Thread.sleep(9000)
            val t0 = System.currentTimeMillis(); var got = false
            while (!got && System.currentTimeMillis() - t0 < 60000) {
                tile("Crazy Taxi").longClick(); text("Set cover…"); got = d.findObject(By.text("Reset cover")) != null
                d.pressBack(); Thread.sleep(if (got) 800 else 5000)
            }
            check(got) { "nothing was downloaded" }
            launch(); desc("Settings").click(); scrollTo("Clear cover cache").click()
            d.wait(Until.findObject(By.textStartsWith("Removed 2 covers")), 10000) ?: error("no message after clearing")
            Thread.sleep(5000); openLibrary(); tile("Crazy Taxi").longClick(); text("Set cover…"); check(d.findObject(By.text("Reset cover")) == null) { "still there" }; d.pressBack(); Thread.sleep(800)
            // switched off: Refresh covers brings back only the picture on the disc
            launch(); desc("Settings").click(); scrollTo("Download cover art").click(); Thread.sleep(600); scrollTo("Refresh covers").click()
            d.wait(Until.findObject(By.textStartsWith("Added 1 cover")), 30000) ?: error("unexpected result with downloads off")
            openLibrary(); tile("Crazy Taxi").longClick(); text("Set cover…"); check(d.findObject(By.text("Reset cover")) == null) { "downloaded although switched off" }; d.pressBack(); Thread.sleep(800)
            d.executeShellCommand("rm -rf /sdcard/Download/DenOnline"); launch(); openLibrary(); desc("More options").click(); text("Rescan folders").click(); Thread.sleep(9000)
            check(gone("Crazy Taxi", 20000)) { "still listed" }
        }
        finish()
    }

    @Test fun games() {
        d.setOrientationNatural()
        step("start") { begin() }
        assertTrue("the app didn't open, see report.txt", failures == 0)
        for (g in GAMES) step("play $g") {
            start(g)
            val a = shot("play_$g")!!; val c = colours(a)
            log("     $g: ${fps()} colours=$c")
            check(c > 25) { "the picture looks empty ($c colours)" }
            leave()
        }
        step("ten quick game changes") {
            repeat(10) { i ->
                val g = GAMES[i]; openLibrary(); tile(g).click()
                val t0 = System.currentTimeMillis()
                while (d.findObject(By.desc("Menu")) == null || d.findObject(By.text("Start over")) != null) { d.findObject(By.text("Start over"))?.click(); Thread.sleep(300); check(System.currentTimeMillis() - t0 < 60000) { "$g didn't start" } }
                Thread.sleep(700L + 300 * (i % 3)); leave()
            }
        }
        step("damaged and locked files are refused") {
            for ((t, why) in listOf("Broken Program" to "damaged", "Locked Test" to "password")) {
                launch(); openLibrary(); tile(t).click()
                d.wait(Until.findObject(By.textContains(why)), 20000) ?: error("$t: no clear message")
                shot("refused_$t")
            }
            launch(); start("Sunset Circuit"); check(colours(shot("after_refusal")!!) > 25); leave()
        }
        step("in-game features") {
            start("Little Harbor")
            menu(); scrollTo("Show FPS counter").click(); d.pressBack(); d.wait(Until.gone(By.text("Resume")), 3000)
        }
        step("save and load state") {
            launch(); start("Little Harbor"); Thread.sleep(2000); log("     " + fps())
            menu(); text("Quick save").click(); Thread.sleep(2500); shot("after_quick_save"); Thread.sleep(3000)
            menu(); text("Quick load").click(); Thread.sleep(1500); shot("after_quick_load")
            menu(); d.findObject(By.textStartsWith("All save states")).click(); text("Save states"); Thread.sleep(1200); shot("save_states")
            text("Slot 1"); text("Back to game").click()
        }
        step("landscape") { d.setOrientationLeft(); Thread.sleep(3500); val b = shot("landscape")!!; log("     " + fps()); check(colours(b) > 25) }
        step("screen filters") {
            for (f in listOf("Scanlines", "CRT", "Sharp")) { menu(); scrollTo(f).click(); Thread.sleep(300); d.pressBack(); Thread.sleep(1500); check(colours(shot("filter_$f")!!) > 25) { "$f is blank" } }
        }
        step("resolutions") {
            for (r in listOf("Original", "3×", "4×")) { menu(); pick("Resolution", r); Thread.sleep(300); d.pressBack(); Thread.sleep(9000); check(colours(shot("res_$r")!!) > 25) { "$r is blank" }; log("     $r: ${fps()}") }
        }
        step("background and return") { d.pressHome(); Thread.sleep(2500); launchKeep(); desc("Menu", 15000); Thread.sleep(4000); check(colours(shot("returned")!!) > 25) { "blank after returning" } }
        step("save and load quickly") {
            menu(); scrollTo("Quick Save / Load buttons (slot 1)").click(); d.pressBack(); Thread.sleep(1500); shot("quick_buttons")
            repeat(3) { round ->
                repeat(12) { desc("Quick save to slot 1").click(); Thread.sleep(120L + 60 * (it % 5)); desc("Quick load slot 1").click(); Thread.sleep(200L * (it % 4)) }
                if (round == 0) d.setOrientationNatural() else if (round == 1) d.setOrientationLeft() else { d.pressHome(); Thread.sleep(1500); launchKeep() }
                Thread.sleep(3500); check(colours(shot("quick_$round")!!) > 25) { "blank after round $round" }
            }
            menu(); scrollTo("Quick Save / Load buttons (slot 1)").click(); d.pressBack(); Thread.sleep(1500); log("     " + fps())
        }
        step("rewind") {
            menu(); scrollTo("Rewind (hold ⏪)").click(); d.pressBack(); Thread.sleep(6000)
            val b = desc("Rewind, hold to go back in time"); b.click(2500); shot("rewind"); check(d.findObject(By.desc("Menu")) != null)
        }
        step("fast-forward") { d.findObject(By.descStartsWith("Fast-forward")).click(); Thread.sleep(12000); log("     " + fps()); shot("fast_forward"); d.findObject(By.descStartsWith("Fast-forward")).click() }
        step("menu pictures") { d.setOrientationNatural(); Thread.sleep(2500); shot("portrait"); menu(); shot("menu"); scrollTo("Screen filter"); shot("menu_2"); scrollTo("Controller"); shot("menu_3"); d.pressBack() }
        step("resume where you left off") {
            leaveToHome(); shot("home_continue")
            (d.wait(Until.findObject(By.descStartsWith("Resume ")), 8000) ?: error("no Resume button")).click()
            desc("Menu", 30000); Thread.sleep(4000); check(colours(shot("resumed")!!) > 25)
        }
        step("sorting") {
            openLibrary(); desc("Sort games").click(); text("Recently played"); Thread.sleep(600); shot("sort_menu"); text("Recently played").click(); Thread.sleep(1500); shot("sort_recent")
            fun top(a: String, b: String) = check(tileTop(a) <= tileTop(b)) { "$a should come before $b" }
            top("Little Harbor", "Coral Drift")
            desc("Sort games").click(); text("Most played").click(); Thread.sleep(1500); shot("sort_most"); desc("Sort games").click(); text("Recently added").click(); Thread.sleep(1500); shot("sort_added")
            launch(); openLibrary(); Thread.sleep(1000); check(gone("All games")) { "sorting wasn't remembered" }
            desc("Sort games").click(); text("A–Z").click(); Thread.sleep(1000); text("All games"); desc("Show as list").click(); Thread.sleep(1500); shot("list_played"); desc("Show as grid").click()
        }
        step("disc swap") {
            launch(); start("Star Courier"); menu(); scrollTo("Disc 2").click(); Thread.sleep(2500); shot("disc_2")
            check(d.findObject(By.text("Can't start game")) == null)
        }
        step("settings") { launch(); desc("Settings").click(); Thread.sleep(1500); shot("settings_1")
            repeat(7) { d.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f); Thread.sleep(400); shot("settings_${it + 2}") } }
        finish()
    }

    /**
     * Every file type and variant the app opens (tools/demos/matrix.py makes the dummy games). Each one shows
     * its own name on screen; the sheets put those pictures side by side so a wrong disc is easy to spot.
     */
    @Test fun formats() {
        d.setOrientationNatural()
        val titles = File(ctx.getExternalFilesDir(null), "titles.txt").readLines().filter { it.isNotBlank() }
        val pictures = ArrayList<Pair<String, Bitmap>>()
        if (phone) step("start on a phone that is in use") {
            launch(); Thread.sleep(6000)
            for (i in 1..5) try { d.findObject(By.text("No thanks"))?.click(); break } catch (e: StaleObjectException) { Thread.sleep(1000) }
            Thread.sleep(2500)
            text("My library", 15000).click(); Thread.sleep(3000)
            addFolder("DenFormats", button = if (d.findObject(By.textContains("Add game folder")) != null) "Add game folder" else "Add folder", done = "Found ${titles.size} games.")
        } else step("start") {
            launch(); (d.wait(Until.findObject(By.text("No thanks")), 60000) ?: error("no cover question")).click(); Thread.sleep(1500)
            addFolder("DenFormats"); val got = d.findObject(By.text(Pattern.compile("[0-9]+ games ready"))).text
            log("     $got"); check(got == "${titles.size} games ready") { "expected ${titles.size}, got $got" }
        }
        assertTrue("the library isn't right, see report.txt", failures == 0)
        Thread.sleep(8000)   // let the library finish its cover pass
        for (t in titles.filter { !it.startsWith("-") }) step("play $t") {   // "-" in front: installed, not played (to repeat a few)
            start(t)
            fun look(name: String) {
                val b = inst.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
                pictures += name to b; val c = colours(b)
                check(c > 12) { shot("empty_$name"); "$name: the picture looks empty ($c colours)" }
            }
            look(t)
            if (listOf("M3u", "Pair", "Two").any { it in t }) {   // swap, then boot the second disc
                menu(); scrollTo("Disc 2").click(); Thread.sleep(2500)
                check(d.findObject(By.textContains("Couldn't change disc")) == null) { "disc 2 wasn't accepted" }
                menu(); scrollTo("Reset game").click(); Thread.sleep(9000)
                check(d.findObject(By.desc("Menu")) != null) { "stopped after the reset" }; look("$t / 2")
                // Leave with disc 2 in, come back, and the drive must still hold disc 2.
                leave(); openLibrary(); tile(t).click(); text("Continue", 30000).click(); desc("Menu", 15000); Thread.sleep(4000)
                menu(); scrollTo("Disc 2 ✓"); scrollTo("Reset game").click(); Thread.sleep(9000); look("$t / back")
            }
            leave()
        }
        pictures.chunked(24).forEachIndexed { i, part ->
            val w = 360; val h = 400; val sheet = Bitmap.createBitmap(w * 6, h * 4, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(sheet)
            val ink = android.graphics.Paint().apply { color = -1; textSize = 26f }
            part.forEachIndexed { k, (name, b) ->
                val x = (k % 6) * w; val y = (k / 6) * h
                cv.drawBitmap(b, android.graphics.Rect(0, 0, b.width, b.width), android.graphics.Rect(x, y + 36, x + w - 6, y + h - 6), null); cv.drawText(name, x + 4f, y + 28f, ink)
            }
            File(dir, "sheet_$i.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        if (phone) step("take the test folder out again") { launch(); desc("Settings").click(); Thread.sleep(1000)
            var b: androidx.test.uiautomator.UiObject2? = null
            for (i in 0 until 12) { b = d.findObject(By.desc("Remove DenFormats")); if (b != null) break; d.findObjects(By.scrollable(true)).lastOrNull()?.scroll(Direction.DOWN, 0.4f); Thread.sleep(300) }
            (b ?: error("no remove button")).click(); check(d.wait(Until.gone(By.desc("Remove DenFormats")), 10000)) { "still there" }
            launch(); d.pressHome() }
        finish()
    }

    /** The in-game steps that don't depend on the format, on their own (quicker to repeat). */
    @Test fun ingame() {
        d.setOrientationNatural()
        step("start") { begin(); start("Little Harbor"); menu(); scrollTo("Show FPS counter").click(); d.pressBack(); Thread.sleep(1500); d.setOrientationLeft(); Thread.sleep(3000) }
        assertTrue("the app didn't open, see report.txt", failures == 0)
        step("background and return") { d.pressHome(); Thread.sleep(2500); launchKeep(); desc("Menu", 15000); Thread.sleep(4000); check(colours(shot("returned")!!) > 25) { "blank after returning" } }
        step("save and load quickly") {
            menu(); scrollTo("Quick Save / Load buttons (slot 1)").click(); d.pressBack(); Thread.sleep(1500); shot("quick_buttons")
            repeat(3) { round ->
                repeat(12) { desc("Quick save to slot 1").click(); Thread.sleep(120L + 60 * (it % 5)); desc("Quick load slot 1").click(); Thread.sleep(200L * (it % 4)) }
                if (round == 0) d.setOrientationNatural() else if (round == 1) d.setOrientationLeft() else { d.pressHome(); Thread.sleep(1500); launchKeep() }
                Thread.sleep(3500); check(colours(shot("quick_$round")!!) > 25) { "blank after round $round" }
            }
            menu(); scrollTo("Quick Save / Load buttons (slot 1)").click(); d.pressBack(); Thread.sleep(1500); log("     " + fps())
        }
        step("rewind") {
            menu(); scrollTo("Rewind (hold ⏪)").click(); d.pressBack(); Thread.sleep(6000)
            val b = desc("Rewind, hold to go back in time"); b.click(2500); shot("rewind"); check(d.findObject(By.desc("Menu")) != null)
        }
        step("fast-forward") { d.findObject(By.descStartsWith("Fast-forward")).click(); Thread.sleep(12000); log("     " + fps()); shot("fast_forward"); d.findObject(By.descStartsWith("Fast-forward")).click() }
        step("menu pictures") { d.setOrientationNatural(); Thread.sleep(2500); shot("portrait"); menu(); shot("menu"); scrollTo("Screen filter"); shot("menu_2"); scrollTo("Controller"); shot("menu_3"); d.pressBack() }
        finish()
    }

    private fun begin() {
        launch(); d.wait(Until.findObject(By.text(Pattern.compile("No thanks|My library"))), 60000)
        d.findObject(By.text("No thanks"))?.click(); Thread.sleep(1500)
        if (d.findObject(By.text("Add game folder")) != null) addFolder("DenDemos")
    }

    private fun finish() {
        log(if (failures == 0) "ALL PASSED" else "$failures FAILED")
        assertTrue("$failures steps failed, see report.txt", failures == 0)
    }


    companion object {
        val GAMES = listOf("Coral Drift", "Coral Drift Zipped", "Little Harbor", "Star Courier", "Sunset Circuit",
            "CDI Test", "Cue Bin Test", "Seven Zip Test", "Zipped CDI Test", "Playlist Test")
    }
}
