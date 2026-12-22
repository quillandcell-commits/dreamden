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

/** Plain captures for the Google Play pictures: only the four original demos are in the library. */
@RunWith(AndroidJUnit4::class)
class StoreShots : Driver() {
    private fun sharp(crt: Boolean = false, wide: Boolean = false) {
        menu(); pick("Resolution", "4×"); if (wide) pick("Widescreen", "Wide 3D"); if (crt) scrollTo("CRT").click()
        Thread.sleep(400); d.pressBack(); d.wait(Until.gone(By.text("Resume")), 4000); Thread.sleep(2500)
    }

    @Test fun capture() {
        d.setOrientationNatural(); launch(); text("No thanks", 20000).click(); addFolder("DenStore")
        for (g in listOf("Coral Drift", "Star Courier", "Little Harbor")) step(g) { start(g); leave() }
        step("racer") {
            start("Sunset Circuit"); sharp(); shot("portrait_play")
            d.setOrientationLeft(); Thread.sleep(3000); sharp(wide = true); Thread.sleep(3000); shot("landscape_play")
            d.setOrientationNatural(); Thread.sleep(2500); menu(); pick("Widescreen", "Off"); d.pressBack(); Thread.sleep(1500); d.setOrientationLeft()
        }
        step("states") {
            d.setOrientationNatural(); Thread.sleep(2500)
            for (i in 1..2) { menu(); d.findObject(By.textStartsWith("All save states")).click(); text("+ New save").click(); Thread.sleep(3500); text("Back to game").click(); Thread.sleep(3500) }
            menu(); d.findObject(By.textStartsWith("All save states")).click(); text("Save states"); Thread.sleep(1500); shot("save_states"); text("Back to game").click(); Thread.sleep(800)
        }
        step("options") { menu(); scrollTo("Texture filter"); Thread.sleep(800); shot("options"); scrollTo("Fishing rod"); Thread.sleep(800)
            // slide the Controller section up to the top of the sheet
            d.findObject(By.text("Controller"))?.visibleBounds?.top?.let { y -> d.swipe(d.displayWidth / 2, y + 10, d.displayWidth / 2, 190, 120) }
            Thread.sleep(1200); shot("controllers"); d.pressBack(); Thread.sleep(800) }
        step("home") { leaveToHome(); Thread.sleep(2500); shot("home") }
        step("library") { openLibrary(); Thread.sleep(2500); shot("library"); desc("Show as list").click(); Thread.sleep(1500); shot("library_list"); desc("Show as grid").click(); Thread.sleep(1000) }
        step("crt") { start("Little Harbor"); sharp(crt = true); d.setOrientationLeft(); Thread.sleep(6000); shot("crt") }
        step("space") { d.setOrientationNatural(); launch(); start("Star Courier"); sharp(); d.setOrientationLeft(); Thread.sleep(6000); shot("space") }
        step("sea") { d.setOrientationNatural(); launch(); start("Coral Drift"); sharp(); d.setOrientationLeft(); Thread.sleep(6000); shot("sea"); d.setOrientationNatural() }
        log("done, $failures failed")
    }

    /** Only the library picture (a redraw can interrupt it in [capture]). */
    @Test fun libraryOnly() {
        d.setOrientationNatural(); launch(); text("No thanks", 20000).click(); addFolder("DenStore")
        step("library") { Thread.sleep(8000); launch(); Thread.sleep(3000); text("My library", 15000).click(); Thread.sleep(6000); shot("library") }
    }
}
