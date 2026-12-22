package com.quillandcell.den128.core

import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.quillandcell.den128.domain.LaunchPlan
import java.io.Closeable
import java.io.File

/** GPU post-processing presets (gl_renderer.cpp). */
enum class ShaderPreset(val id: Int, val label: String) { NONE(0, "Clean"), SCANLINES(1, "Scanlines"), CRT(2, "CRT"), SHARP(3, "Sharp") }

/** How the picture fills the screen (gl_renderer.cpp). */
enum class AspectMode(val id: Int) { ORIGINAL(0), STRETCH(1), INTEGER(2) }

/** What is plugged into the console (libretro device ids the core understands). */
enum class PadType(val retroDevice: Int, val label: String, val help: String) {
    CONTROLLER(1, "Controller", "The standard pad: stick, D-pad, A B X Y and two analog triggers."),
    ARCADE_STICK(0x401, "Arcade stick", "Six buttons for fighting games: C and Z are on L1 and R1."),
    LIGHT_GUN(4, "Light gun", "Touch the picture to aim and fire. L reloads, B is the gun's second button."),
    WHEEL(0x801, "Racing wheel", "Steer with the stick, triggers are the pedals."),
    TWIN_STICK(0x201, "Twin stick", "Left controls move the left stick, A B X Y the right one."),
    FISHING(0x601, "Fishing rod", "Tilt the right stick to swing the rod."),
    MARACAS(0x501, "Maracas", "Each stick is one maraca."),
    DUAL_STICK(0xA01, "Two sticks", "An extended pad with a second stick, for the few games that support it."),
    ;
    val extended get() = this == FISHING || this == MARACAS || this == DUAL_STICK
}

/**
 * One running game. Thin Kotlin handle over the native EmuSession (which owns
 * the emulation thread). Create with [open]; always [close] or [closeInBackground].
 *
 * libretro cores are process-wide singletons, so opens and closes are serialised
 * by [lifecycle]: a new game (or the self-test) waits until the previous session
 * has been fully torn down, even when that teardown runs in the background.
 */
class EmulatorSession private constructor(@Volatile private var handle: Long) : Closeable {

    companion object {
        internal val lifecycle = Mutex()

        /**
         * Opens the core and loads a game. Throws [EmulatorException] with a user-readable reason.
         * Not cancellable once native work has started: a caller cancelled mid-open must
         * close the returned session itself (see PlayerViewModel).
         *
         * @param gamePath real path, or a virtual "/saf/<folderId>/..." path served by [SafVfs]
         * @param memoryCardFile this game's first memory card file (see LaunchPlan.memoryCardName)
         */
        suspend fun open(
            paths: CorePaths,
            gamePath: String,
            memoryCardFile: File? = null,
            padType: PadType = PadType.CONTROLLER,
            options: Map<String, String> = emptyMap(),
        ): EmulatorSession = withContext(Dispatchers.IO + NonCancellable) {
            lifecycle.withLock {
                NativeBridge.load()
                val err = arrayOfNulls<String>(1)
                val h = NativeBridge.nativeCreate(NativeBridge.CORE_LIB, paths.system.absolutePath,
                    paths.saves.absolutePath, err)
                if (h == 0L) throw EmulatorException(err[0] ?: "Could not start the emulator core")
                options.forEach { (k, v) -> NativeBridge.nativeSetOption(h, k, v) }
                // The core writes this game's cards itself: <name>.A1.bin, <name>.A2.bin ...
                memoryCardFile?.let { NativeBridge.nativeSetOption(h, OPT_CARD_NAME, it.name.removeSuffix(LaunchPlan.CARD_SUFFIX)) }
                NativeBridge.nativeLoadGame(h, gamePath, "")?.let { msg ->
                    NativeBridge.nativeDestroy(h)
                    throw EmulatorException(msg)
                }
                for (port in 0 until MAX_PORTS) NativeBridge.nativeSetControllerType(h, port, padType.retroDevice)
                EmulatorSession(h)
            }
        }

        private const val OPT_CARD_NAME = "den_vmu_basename"
        const val MAX_PORTS = 4
    }

    private inline fun <T> ifOpen(block: (Long) -> T): T? = handle.takeIf { it != 0L }?.let(block)

    fun start() { ifOpen { NativeBridge.nativeStart(it) } }
    /** Non-blocking: pausing also queues a memory-card flush on the emulation thread. */
    fun setPaused(paused: Boolean) { ifOpen { NativeBridge.nativeSetPaused(it, paused) } }
    /** null blocks (briefly) until the renderer has released the old surface. */
    fun setSurface(surface: Surface?) { ifOpen { NativeBridge.nativeSetSurface(it, surface) } }
    fun setButtons(port: Int, mask: Int) { ifOpen { NativeBridge.nativeSetButtons(it, port, mask) } }
    fun setAnalog(port: Int, stick: Int, x: Int, y: Int) { ifOpen { NativeBridge.nativeSetAnalog(it, port, stick, x, y) } }
    fun setFastForward(on: Boolean) { ifOpen { NativeBridge.nativeSetFastForward(it, on) } }
    fun setFastForwardSpeed(speed: Int) { ifOpen { NativeBridge.nativeSetFastForwardSpeed(it, speed) } }
    fun setSmoothing(on: Boolean) { ifOpen { NativeBridge.nativeSetSmoothing(it, on) } }
    fun setShader(p: ShaderPreset) { ifOpen { NativeBridge.nativeSetShader(it, p.id) } }
    fun setAspectMode(m: AspectMode) { ifOpen { NativeBridge.nativeSetAspectMode(it, m.id) } }
    /** One step every half second; [maxMb] caps the history (each full state is ~27 MB). */
    fun setRewindEnabled(on: Boolean, maxMb: Int = 192, interval: Int = 30) {
        ifOpen { NativeBridge.nativeSetRewindEnabled(it, on, maxMb, interval) }
    }
    /** While true, every displayed frame steps back in time (audio muted). */
    fun setRewinding(on: Boolean) { ifOpen { NativeBridge.nativeSetRewinding(it, on) } }
    val coreVersion: String get() = ifOpen { NativeBridge.nativeCoreVersion(it) } ?: ""

    /** Latest frame as a Bitmap (for save-state thumbnails), or null before the first frame. */
    suspend fun screenshot(): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        val px = ifOpen { NativeBridge.nativeScreenshot(it) } ?: return@withContext null
        val w = px[0]; val h = px[1]
        if (w <= 0 || h <= 0) return@withContext null
        android.graphics.Bitmap.createBitmap(px, 2, w, w, h, android.graphics.Bitmap.Config.ARGB_8888)
    }

    fun setPadType(type: PadType) { ifOpen { h -> for (p in 0 until MAX_PORTS) NativeBridge.nativeSetControllerType(h, p, type.retroDevice) } }

    /** Any core option, live (the core re-reads options on its next frame). */
    fun setOption(key: String, value: String) { ifOpen { NativeBridge.nativeSetOption(it, key, value) } }

    fun setTriggers(port: Int, l: Int, r: Int) { ifOpen { NativeBridge.nativeSetTriggers(it, port, l, r) } }
    /** Light gun: [x],[y] = position on the surface, 0..1. [buttons] = [GunButtons]. */
    fun setGun(port: Int, x: Float, y: Float, offscreen: Boolean, buttons: Int) {
        ifOpen { NativeBridge.nativeSetGun(it, port, x, y, offscreen, buttons) }
    }
    /** Why the core gave up on this game, or null while all is well. */
    val coreError: String? get() = ifOpen { NativeBridge.nativeCoreError(it) }
    /** True when this device couldn't start OpenGL ES 3. */
    val graphicsFailed: Boolean get() = ifOpen { NativeBridge.nativeGraphicsFailed(it) } ?: false

    /** Active GameShark codes, already normalized. False if the core can't do cheats. */
    suspend fun setCheats(codes: List<String>): Boolean =
        withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeSetCheats(it, codes.toTypedArray()) } ?: false }
    /** Non-blocking. */
    fun reset() { ifOpen { NativeBridge.nativeReset(it) } }
    val measuredFps: Float get() = ifOpen { NativeBridge.nativeMeasuredFps(it) } ?: 0f
    /** (strong, weak) rumble 0..65535 the game currently requests for [port]. */
    fun rumble(port: Int): Pair<Int, Int> {
        val v = ifOpen { NativeBridge.nativeGetRumble(it, port) } ?: 0
        return (v ushr 16) to (v and 0xFFFF)
    }

    suspend fun saveState(path: String): Boolean = withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeSaveState(it, path) } ?: false }
    suspend fun loadState(path: String): Boolean = withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeLoadState(it, path) } ?: false }
    suspend fun discCount(): Int = withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeDiscCount(it) } ?: 1 }
    suspend fun currentDisc(): Int = withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeCurrentDisc(it) } ?: 0 }
    suspend fun swapDisc(index: Int): Boolean = withContext(Dispatchers.IO) { ifOpen { NativeBridge.nativeSwapDisc(it, index) } ?: false }

    /** Blocking teardown (stops the thread and unloads). Prefer [closeInBackground] on the UI thread. */
    override fun close() {
        val h = detach() ?: return
        kotlinx.coroutines.runBlocking { lifecycle.withLock { NativeBridge.nativeDestroy(h) } }
    }

    /**
     * Non-blocking teardown for the UI thread: the handle is invalidated immediately (all
     * calls become no-ops) and the native destroy runs on [scope]'s IO pool. The next
     * [open] waits for it via [lifecycle]. Detach the surface first if it is still alive.
     */
    fun closeInBackground(scope: CoroutineScope, beforeDestroy: (suspend (EmulatorSession) -> Unit)? = null) {
        if (closing) return
        closing = true
        scope.launch(Dispatchers.IO + NonCancellable) {
            lifecycle.withLock {
                // e.g. the exit auto-save: runs while the session is still alive, and inside the
                // lock, so relaunching the same game immediately waits for it.
                beforeDestroy?.let { runCatching { it(this@EmulatorSession) } }
                val h = detach() ?: return@withLock
                NativeBridge.nativeDestroy(h)
            }
        }
    }

    @Volatile private var closing = false

    @Synchronized
    private fun detach(): Long? {
        val h = handle
        handle = 0
        return h.takeIf { it != 0L }
    }
}

/** Bits = RETRO_DEVICE_ID_LIGHTGUN_*. */
object GunButtons {
    const val TRIGGER = 1 shl 2
    const val B = 1 shl 3
    const val START = 1 shl 6
    const val UP = 1 shl 9
    const val DOWN = 1 shl 10
    const val LEFT = 1 shl 11
    const val RIGHT = 1 shl 12
    const val RELOAD = 1 shl 16
}

class EmulatorException(message: String) : Exception(message)
