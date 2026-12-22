package com.quillandcell.den128.uitest

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern

/** Finds and taps things in the installed app the way a player would. Writes pictures and report.txt. */
abstract class Driver {
    protected val inst = InstrumentationRegistry.getInstrumentation()
    protected val ctx = inst.context
    protected val d = UiDevice.getInstance(inst)
    protected val pkg = "com.quillandcell.dreamden"
    protected val dir = File(ctx.getExternalFilesDir(null), "shots").apply { deleteRecursively(); mkdirs() }
    protected val report = File(dir, "report.txt")
    protected var failures = 0
    /** Set when the test runs on somebody's own phone: nothing is reset, and waits are shorter. */
    protected val phone = InstrumentationRegistry.getArguments().getString("phone") != null
    init {
        d.wakeUp(); d.executeShellCommand("wm dismiss-keyguard"); d.executeShellCommand("svc power stayon true"); d.executeShellCommand("settings put system screen_off_timeout 1800000")
        Thread.sleep(1000)
        // A busy PC makes Android's own apps miss their deadlines; their dialogs would cover ours.
        // Freezes of our app are read from the log instead.
        d.executeShellCommand("settings put global hide_error_dialogs 1")
        for (i in 1..3) d.findObject(By.res("android:id/aerr_wait"))?.let { it.click(); Thread.sleep(1500) }
    }
    protected var n = 0

    protected fun log(s: String) { report.appendText(s + "\n"); Log.i("DeviceTest", s) }
    protected fun step(name: String, block: () -> Unit) {
        val t = System.currentTimeMillis()
        try {
            // The app redrew something between finding it and tapping it: look again.
            try { block() } catch (e: StaleObjectException) { log("     again: $name"); Thread.sleep(1500); d.pressBack(); d.pressBack(); launch(); block() }
            log("PASS $name (${System.currentTimeMillis() - t} ms)") }
        catch (e: Throwable) { failures++; log("FAIL $name: ${e.message}"); shot("FAIL_$name") }
    }
    protected fun shot(name: String): Bitmap? {
        val b = inst.uiAutomation.takeScreenshot() ?: return null
        val soft = b.copy(Bitmap.Config.ARGB_8888, false)
        File(dir, "%02d_%s.png".format(n++, name.replace(Regex("[^A-Za-z0-9]+"), "_"))).outputStream().use { soft.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return soft
    }
    protected fun text(t: String, wait: Long = 8000): UiObject2 = d.wait(Until.findObject(By.text(t)), wait) ?: error("\"$t\" isn't on screen")
    protected fun desc(t: String, wait: Long = 8000): UiObject2 = d.wait(Until.findObject(By.desc(t)), wait) ?: error("[$t] isn't on screen")
    /** Scrolls the open sheet or page until [t] shows. */
    protected fun scrollTo(t: String): UiObject2 {
        repeat(70) {
            try {
                d.findObject(By.text(t))?.let { return it }
                d.findObjects(By.scrollable(true)).lastOrNull()?.scroll(Direction.DOWN, 0.6f) ?: d.waitForIdle(500)
            } catch (e: StaleObjectException) { Thread.sleep(700) }
        }
        error("\"$t\" not found by scrolling")
    }
    /** How far down the page a game is, from the top of the library. */
    protected fun tileTop(t: String): Int = d.findObject(By.text(t))?.visibleBounds?.let { it.top * 10000 + it.left } ?: Int.MAX_VALUE
    /** Finds a game with the library's search box. */
    protected fun tile(t: String): UiObject2 {
        repeat(6) {
            try {
                val box = d.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000) ?: error("no search box")
                if (box.text != t) box.text = t
                d.wait(Until.hasObject(By.text(t).clazz("android.widget.TextView")), 4000)
                d.findObject(By.text(t).clazz("android.widget.TextView"))?.let { return it }
            } catch (e: StaleObjectException) { Thread.sleep(500) }
        }
        error("$t isn't in the library")
    }
    /** Taps [choice] in the setting called [title] (other settings have the same words). */
    protected fun pick(title: String, choice: String) {
        repeat(20) { try {
            val y = d.findObject(By.text(title))?.visibleBounds?.bottom
            if (y != null && y < d.displayHeight * 3 / 4) d.findObjects(By.text(choice)).filter { it.visibleBounds.top >= y }.minByOrNull { it.visibleBounds.top }?.let { it.click(); Thread.sleep(400); return }
            d.findObjects(By.scrollable(true)).lastOrNull()?.scroll(Direction.DOWN, 0.25f); Thread.sleep(200)
        } catch (e: StaleObjectException) { Thread.sleep(700) } }
        error("$title / $choice not found")
    }
    protected fun launch() {
        d.executeShellCommand("cmd statusbar collapse")
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        d.wait(Until.hasObject(By.pkg(pkg).depth(0)), 20000); d.waitForIdle()
    }
    protected fun openLibrary() {
        if (d.findObject(By.desc("Sort games")) != null) { d.findObject(By.desc("Clear search"))?.click(); return }
        launch(); text("My library", 15000).click(); desc("Sort games")
    }
    protected fun colours(b: Bitmap): Int {
        val seen = HashSet<Int>()
        for (y in 0 until 60) for (x in 0 until 60) {
            val c = b.getPixel(b.width * (20 + x) / 100, b.height * (20 + y) / 100)
            seen += ((c shr 20) and 0xF) * 256 + ((c shr 12) and 0xF) * 16 + ((c shr 4) and 0xF)
        }
        return seen.size
    }
    protected fun start(title: String) {
        openLibrary()
        d.wait(Until.hasObject(By.scrollable(true)), 3000); try { tile(title).click() } catch (e: StaleObjectException) { tile(title).click() }
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 60000) {
            d.findObject(By.text("Can't start game"))?.let { shot("error"); d.pressBack(); error("the app said it can't start this game") }
            d.findObject(By.text("Start over"))?.click()
            d.findObject(By.text("Got it"))?.click()   // Android's own "Viewing full screen" tip, once
            if (d.findObject(By.desc("Menu")) != null) break
            Thread.sleep(300)
        }
        desc("Menu", 1000)
        Thread.sleep(if (phone) 3500 else 7000)
    }
    protected fun leave() { d.pressBack(); Thread.sleep(800); d.pressBack(); d.wait(Until.hasObject(By.desc("Sort games")), 10000) }
    protected fun menu() {
        if (d.findObject(By.text("Resume")) == null) desc("Menu", 15000).click() else { d.pressBack(); Thread.sleep(1500); desc("Menu", 15000).click() }   // always from the top
        text("Resume", 15000); Thread.sleep(600)
    }
    protected fun gone(t: String, wait: Long = 10000) = d.wait(Until.gone(By.text(t)), wait)
    protected fun fps(): String = d.findObject(By.text(Pattern.compile("[0-9]+ fps")))?.text ?: "?"

    protected fun text2(re: String): UiObject2 = d.wait(Until.findObject(By.text(Pattern.compile(re)).enabled(true)), 8000) ?: error("no button /$re/")
    protected fun leaveToHome() { d.pressBack(); Thread.sleep(800); d.pressBack(); Thread.sleep(2500); launch() }
    /** Back to the running app without restarting it, like tapping its icon. */
    protected fun launchKeep() { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** Adds Download/[path] through Android's own folder picker. */
    protected fun addFolder(vararg path: String, button: String = "Add game folder", done: String? = null) {
        (d.wait(Until.findObject(By.textContains(button)), 4000) ?: desc(button)).click()
        check(d.wait(Until.hasObject(By.pkg(Pattern.compile("com\\.(google\\.)?android\\.documentsui"))), 15000)) { "folder picker didn't open" }
        if (d.wait(Until.findObject(By.text("Download")), 6000) == null) {
            (d.findObject(By.desc("Show roots")) ?: error("no roots button")).click(); Thread.sleep(1000)
            d.findObjects(By.text(Pattern.compile("(?i).*(sdk|phone|storage|pixel|oneplus|cph).*"))).last().click(); Thread.sleep(1500)
        }
        for (f in listOf("Download", *path)) { text(f).click(); Thread.sleep(1200) }
        text2("(?i)use this folder").click(); text2("(?i)allow").click()
        d.wait(Until.hasObject(By.pkg(pkg).depth(0)), 10000)
        check(d.wait(Until.hasObject(if (done != null) By.text(done) else By.text(Pattern.compile("[0-9]+ games ready"))), 30000)) { "no games found" }
    }
}
