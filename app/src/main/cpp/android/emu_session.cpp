#include "emu_session.h"

#include <android/log.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>
#include <zlib.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "den-session", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "den-session", __VA_ARGS__)

namespace den {
using Clock = std::chrono::steady_clock;

namespace {
Clock::duration frameDuration(double fps) {
    if (!(fps > 1.0 && fps < 1000.0)) fps = 60.0;
    return std::chrono::duration_cast<Clock::duration>(std::chrono::duration<double>(1.0 / fps));
}
}  // namespace

namespace { std::atomic<EmuSession*> g_session{nullptr}; }

// Called by the core in the middle of a frame, on the emu thread.
uintptr_t EmuSession::currentFramebuffer() {
    EmuSession* s = g_session.load();
    return s ? s->renderer_.framebuffer() : 0;
}

EmuSession::EmuSession() { g_session = this; }

EmuSession::~EmuSession() {
    stop();
    {
        std::lock_guard<std::mutex> lock(windowMutex_);
        if (pendingWindow_) ANativeWindow_release(pendingWindow_);
        pendingWindow_ = nullptr;
    }
    core_.close();
    EmuSession* self = this;
    g_session.compare_exchange_strong(self, nullptr);
}

void EmuSession::setGun(unsigned port, float x, float y, bool offscreen, uint32_t buttons) {
    // Surface fraction -> fraction of the picture -> libretro -32767..32767.
    const float rw = rect_[2].load(), rh = rect_[3].load();
    const float px = rw > 0 ? (x - rect_[0].load()) / rw : x, py = rh > 0 ? (y - rect_[1].load()) / rh : y;
    GunState g;
    g.offscreen = offscreen || px < 0 || px > 1 || py < 0 || py > 1;
    auto conv = [](float v) { v = v < 0 ? 0 : (v > 1 ? 1 : v); return int16_t((v * 2 - 1) * 32767); };
    g.x = conv(px);
    g.y = conv(py);
    g.buttons = buttons;
    core_.setGun(port, g);
}

void EmuSession::ensureTarget() {
    const AvInfo& av = core_.avInfo();
    renderer_.ensureTarget(std::max({av.maxWidth, lastW_, 640u}), std::max({av.maxHeight, lastH_, 480u}));
}

bool EmuSession::startGl() {
    if (!renderer_.init()) return false;
    ensureTarget();
    core_.contextReset();
    return true;
}

bool EmuSession::openCore(const std::string& coreLib, const std::string& systemDir,
                          const std::string& saveDir, std::string* error) {
    core_.setSystemDirectory(systemDir);
    core_.setSaveDirectory(saveDir);
    core_.setHwCallbacks(&EmuSession::currentFramebuffer, &GlRenderer::procAddress);
    core_.setVideoSink([this](const void* d, unsigned w, unsigned h, size_t, PixelFormat) {
        if (d != RETRO_HW_FRAME_BUFFER_VALID || !w || !h) return;   // duplicate: keep the last picture
        lastW_ = w; lastH_ = h;
        renderer_.setFrame(w, h);
    });
    core_.setAudioSink([this](const int16_t* s, size_t n) {
        produced_ += n;
        if (!fastForward_ && !rewinding_) ring_.write(s, n);   // fast-forward / rewind run silent
    });
    core_.setRumbleSink([this](unsigned port, bool strong, uint16_t strength) {
        if (port >= LibretroCore::kPorts) return;
        uint32_t cur = rumble_[port].load();
        uint32_t next = strong ? ((uint32_t(strength) << 16) | (cur & 0xFFFF))
                               : ((cur & 0xFFFF0000u) | strength);
        rumble_[port].store(next);
    });
    return core_.open(coreLib, error);
}

bool EmuSession::loadGame(const std::string& path, const std::string& memoryCardPath, std::string* error) {
    if (!core_.loadGame(path, error)) return false;
    memoryCardPath_ = memoryCardPath;
    if (!memoryCardPath_.empty()) core_.loadSaveRam(memoryCardPath_);
    return true;
}

void EmuSession::start() {
    std::lock_guard<std::mutex> lock(cmdMutex_);
    if (running_ || thread_.joinable()) return;
    audio_.open(core_.avInfo().sampleRate);
    audio_.start();
    running_ = true;
    thread_ = std::thread(&EmuSession::loop, this);
}

void EmuSession::stop() {
    std::lock_guard<std::mutex> stopLock(stopMutex_);
    {
        std::lock_guard<std::mutex> lock(cmdMutex_);
        running_ = false;   // under cmdMutex_: no command can be enqueued after this point
    }
    cmdCv_.notify_all();
    if (thread_.joinable()) thread_.join();   // loop drains every queued command before exiting
    audio_.close();
    if (!memoryCardPath_.empty()) core_.saveSaveRamIfChanged(memoryCardPath_);
}

void EmuSession::setPaused(bool p) {
    paused_ = p;
    if (p) {
        audio_.pause();
        for (auto& r : rumble_) r = 0;
        // save the memory card whenever the app leaves the foreground (async: never block the UI thread)
        post([this] { if (!memoryCardPath_.empty()) core_.saveSaveRamIfChanged(memoryCardPath_); });
    } else {
        ring_.clear();
        audio_.start();
    }
    cmdCv_.notify_all();
}

void EmuSession::setWindow(ANativeWindow* window) {
    uint64_t ticket;
    {
        std::lock_guard<std::mutex> lock(windowMutex_);
        if (pendingWindow_) ANativeWindow_release(pendingWindow_);
        pendingWindow_ = window;
        if (pendingWindow_) ANativeWindow_acquire(pendingWindow_);
        ticket = ++windowRequested_;
    }
    cmdCv_.notify_all();
    if (window) return;   // attaching can be asynchronous

    // Detaching must be synchronous: after surfaceDestroyed() returns, the window is gone.
    std::unique_lock<std::mutex> lock(windowMutex_);
    if (!running_) {               // no emu thread: nothing can be drawing
        windowApplied_ = ticket;
        return;
    }
    if (!windowCv_.wait_for(lock, std::chrono::seconds(3), [&] { return windowApplied_ >= ticket || !running_; }))
        LOGW("emu thread did not release the surface within 3 s");
}

// Emu thread only.
void EmuSession::applyWindowChange() {
    ANativeWindow* win = nullptr;
    uint64_t ticket;
    {
        std::lock_guard<std::mutex> lock(windowMutex_);
        if (windowApplied_ == windowRequested_) return;
        win = pendingWindow_;
        pendingWindow_ = nullptr;
        ticket = windowRequested_;
    }
    if (win) {
        renderer_.attach(win);
        ANativeWindow_release(win);
    } else {
        renderer_.detachSurface();
    }
    {
        std::lock_guard<std::mutex> lock(windowMutex_);
        windowApplied_ = ticket;
    }
    windowCv_.notify_all();
}

template <typename R>
R EmuSession::runOnEmuThread(std::function<R()> fn) {
    std::future<R> fut;
    {
        std::unique_lock<std::mutex> lock(cmdMutex_);
        if (running_) {
            auto task = std::make_shared<std::packaged_task<R()>>(std::move(fn));
            fut = task->get_future();
            commands_.emplace_back([task] { (*task)(); });
        }
    }
    if (fut.valid()) {
        cmdCv_.notify_all();
        return fut.get();   // the loop always drains the queue before exiting, so this returns
    }
    // No emu thread (not started, or stopped): run here, never concurrently with stop().
    std::lock_guard<std::mutex> stopLock(stopMutex_);
    return fn();
}

void EmuSession::post(std::function<void()> fn) {
    {
        std::lock_guard<std::mutex> lock(cmdMutex_);
        if (!running_) return;   // stop() flushes the memory card itself
        commands_.emplace_back(std::move(fn));
    }
    cmdCv_.notify_all();
}

void EmuSession::setControllerType(unsigned port, unsigned device) {
    if (running_) post([this, port, device] { core_.setControllerType(port, device); });
    else {
        std::lock_guard<std::mutex> stopLock(stopMutex_);
        core_.setControllerType(port, device);
    }
}

void EmuSession::drainCommands() {
    std::deque<std::function<void()>> todo;
    {
        std::lock_guard<std::mutex> lock(cmdMutex_);
        todo.swap(commands_);
    }
    for (auto& c : todo) c();
}

// Only the snapshot itself needs the emu thread (a few dozen ms). Packing and file access stay on
// the caller's background thread, so a rotation or Home press never waits for storage.
bool EmuSession::saveState(const std::string& path) {
    const auto t0 = Clock::now();
    std::vector<uint8_t> data;
    if (!runOnEmuThread<bool>([&] { return !core_.stopped() && core_.serialize(data); })) return false;
    const auto t1 = Clock::now();
    // A state is ~28 MB of mostly empty memory: fast gzip brings it down to a few MB.
    const std::string tmp = path + ".tmp";
    gzFile f = gzopen(tmp.c_str(), "wb1");
    if (!f) return false;
    gzbuffer(f, 256 * 1024);
    bool ok = gzwrite(f, data.data(), unsigned(data.size())) == int(data.size());
    ok = (gzclose(f) == Z_OK) && ok;
    if (!ok) { remove(tmp.c_str()); return false; }
    using ms = std::chrono::milliseconds;
    LOGI("state saved: %lld ms in the core, %lld ms writing", (long long)std::chrono::duration_cast<ms>(t1 - t0).count(),
         (long long)std::chrono::duration_cast<ms>(Clock::now() - t1).count());
    return rename(tmp.c_str(), path.c_str()) == 0;  // atomic replace
}

bool EmuSession::loadState(const std::string& path) {
    gzFile f = gzopen(path.c_str(), "rb");
    if (!f) return false;
    gzbuffer(f, 256 * 1024);
    std::vector<uint8_t> data;
    data.reserve(size_t(32) << 20);
    std::vector<uint8_t> buf(size_t(256) << 10);
    int n;
    while ((n = gzread(f, buf.data(), unsigned(buf.size()))) > 0) {
        data.insert(data.end(), buf.begin(), buf.begin() + n);
        if (data.size() > (size_t(128) << 20)) { n = -1; break; }   // not one of our states
    }
    int err = Z_OK;
    gzerror(f, &err);   // a file cut short ends without n < 0
    if (gzdirect(f)) err = Z_DATA_ERROR;   // not compressed: not one of our states
    gzclose(f);
    if (n < 0 || err != Z_OK || data.empty()) return false;
    return runOnEmuThread<bool>([&] {
        // A bad state can fail halfway with the machine partly overwritten. Keep this moment, and
        // go back to it, so the game carries on as if nothing happened.
        std::vector<uint8_t> undo;
        const bool canUndo = core_.serialize(undo);
        const bool ok = core_.unserialize(data);
        if (!ok) {
            LOGW("state refused: %s", canUndo && core_.unserialize(undo) ? "game continues" : "couldn't go back");
            return false;
        }
        ring_.clear();
        rewind_.clear();   // history before a loaded state is meaningless
        return true;
    });
}

unsigned EmuSession::discCount() { return runOnEmuThread<unsigned>([&] { return core_.discCount(); }); }
unsigned EmuSession::currentDisc() { return runOnEmuThread<unsigned>([&] { return core_.currentDisc(); }); }
bool EmuSession::swapDisc(unsigned i) {
    return runOnEmuThread<bool>([&] { rewind_.clear(); return core_.swapDisc(i); });
}

void EmuSession::setRewindEnabled(bool on, size_t maxBytes, int interval) {
    rewindMax_ = maxBytes;
    rewindInterval_ = interval < 1 ? 1 : interval;
    rewindEnabled_ = on;
    if (!on) rewinding_ = false;
    post([this, on] { rewind_.setMaxBytes(rewindMax_); if (!on) rewind_.clear(); });
}

std::vector<uint32_t> EmuSession::screenshot(unsigned* w, unsigned* h) {
    return runOnEmuThread<std::vector<uint32_t>>([&] {
        std::vector<uint32_t> out;
        *w = *h = 0;
        if (!running_ || !renderer_.readback(640, core_.rotation(), aspect(), out, *w, *h)) { out.clear(); *w = *h = 0; }
        return out;
    });
}
void EmuSession::reset() { post([this] { core_.reset(); ring_.clear(); rewind_.clear(); }); }

bool EmuSession::setCheats(const std::vector<std::string>& codes) {
    return runOnEmuThread<bool>([&] { return core_.setCheats(codes); });
}
bool EmuSession::reloadMemoryCard() {
    return runOnEmuThread<bool>([&] { return !memoryCardPath_.empty() && core_.loadSaveRam(memoryCardPath_); });
}

bool EmuSession::flushMemoryCard() {
    return runOnEmuThread<bool>([&] { return memoryCardPath_.empty() || core_.saveSaveRamIfChanged(memoryCardPath_); });
}

void EmuSession::loop() {
    double fps = core_.avInfo().fps, rate = core_.avInfo().sampleRate;
    LOGI("emu thread start (%.3f fps, %.0f Hz)", fps, rate);
    if (!startGl()) {
        // Nothing can be drawn: tell the UI and only serve commands until stop().
        LOGW("OpenGL ES 3 start-up failed");
        glFailed_ = true;
    }
    auto frameTime = frameDuration(fps);
    auto next = Clock::now();
    auto fpsWindow = Clock::now();
    auto lastCardFlush = Clock::now();
    int fpsFrames = 0;
    double emulated = 0;            // seconds of console time, for the speed line in the log
    auto speedWindow = Clock::now();

    while (running_) {
        applyWindowChange();        // 1) surface changes from the UI thread
        drainCommands();            // 2) save/load state, disc swap, reset
        if (audio_.needsRestart()) audio_.restart();

        // 3) paused or no surface: sleep until something happens
        if (paused_ || glFailed_ || core_.stopped() || !renderer_.hasSurface()) {
            std::unique_lock<std::mutex> lock(cmdMutex_);
            cmdCv_.wait_for(lock, std::chrono::milliseconds(50));
            next = speedWindow = Clock::now();
            emulated = 0;
            continue;
        }

        // 4) emulate (or rewind) + present
        Clock::duration step = frameTime;
        if (rewinding_ && rewindEnabled_) {
            // One step (about half a second of play) every 15 shown frames. At the oldest saved
            // moment stepBack() returns false: hold that picture instead of running forward.
            if (rewindHold_-- <= 0) {
                rewindHold_ = 14;
                if (rewind_.stepBack(stateScratch_)) {
                    core_.unserialize(stateScratch_);
                    for (int i = 0; i < 2; ++i) core_.runFrame();   // redraw that moment
                }
            }
            secondsSinceCapture_ = 0;
            step = frameTime;
        } else {
            rewindHold_ = 0;
            // One run draws one new picture, however long the game took over it: 1/60 s, 1/30 s, or
            // more while loading. The sound made meanwhile says exactly how much time passed.
            produced_ = 0;
            core_.runFrame();
            const double secs = produced_ > 0 ? std::min(double(produced_) / rate, 0.5) : 1.0 / fps;
            emulated += secs;
            step = std::chrono::duration_cast<Clock::duration>(std::chrono::duration<double>(secs / (fastForward_ ? ffSpeed_.load() : 1)));
            if (rewindEnabled_ && (secondsSinceCapture_ += secs) >= rewindInterval_ / 60.0) {
                secondsSinceCapture_ = 0;
                if (core_.serialize(stateScratch_)) rewind_.push(stateScratch_);
            }
        }
        ensureTarget();             // resolution may have changed during the frame
        renderer_.setShader(shader_);
        renderer_.setAspectMode(aspectMode_);
        renderer_.draw(aspect(), smooth_, core_.rotation());
        float r[4];
        renderer_.pictureRect(r);
        for (int i = 0; i < 4; ++i) rect_[i] = r[i];
        if (renderer_.contextLost()) {
            // GPU reset / deep suspend: rebuild the context and let the core re-create its objects.
            LOGW("EGL context lost: rebuilding");
            ANativeWindow* win = renderer_.takeWindow();
            core_.contextDestroy();
            renderer_.destroy();
            if (!startGl()) glFailed_ = true;
            else if (win) renderer_.attach(win);
            if (win) ANativeWindow_release(win);
        }

        // 5) follow PAL(50)/NTSC(60) switches announced via SET_SYSTEM_AV_INFO
        const AvInfo& av = core_.avInfo();
        if (av.fps != fps) {
            fps = av.fps;
            frameTime = frameDuration(fps);
            LOGI("timing changed: %.3f fps", fps);
        }
        if (av.sampleRate != rate) {
            rate = av.sampleRate;
            audio_.setSourceRate(rate);
        }

        // 6) pacing: wall clock, nudged by audio buffer fill to avoid drift/underruns
        // Fast-forward is paced too, so 2×/3×/4× mean what they say.
        {
            next += step;
            if (!rewinding_ && !fastForward_) {   // audio is muted while rewinding / fast-forwarding: pace on the clock alone
                // What will be left in the queue when the next picture is due. (A slow scene delivers
                // its sound in big pieces, so the queue right after a run says nothing.)
                const double left = double(ring_.available()) - std::chrono::duration<double>(step).count() * rate;
                if (left > 3000) next += step / 16;          // too much queued: slow down a touch
                else if (left < 1200) next -= step / 8;      // about to run dry: catch up
            }
            auto now = Clock::now();
            if (next > now) std::this_thread::sleep_until(next);
            else if (now - next > std::chrono::milliseconds(150)) next = now; // fell far behind (or a slow phone at 4×): resync
        }

        auto now = Clock::now();
        ++fpsFrames;
        if (now - fpsWindow >= std::chrono::seconds(1)) {
            measuredFps_ = fpsFrames / std::chrono::duration<float>(now - fpsWindow).count();
            fpsFrames = 0;
            fpsWindow = now;
        }
        if (now - speedWindow >= std::chrono::seconds(5)) {
            LOGI("speed %.0f%%, %.1f pictures/s, sound queue %zu", emulated * 100.0 / std::chrono::duration<double>(now - speedWindow).count(),
                 measuredFps_.load(), ring_.available());
            emulated = 0;
            speedWindow = now;
        }
        // 7) memory card safety net: persist changes every 5 s (cheap memcmp when unchanged)
        if (!memoryCardPath_.empty() && now - lastCardFlush >= std::chrono::seconds(5)) {
            core_.saveSaveRamIfChanged(memoryCardPath_);
            lastCardFlush = now;
        }
    }
    drainCommands();                // anything enqueued before running_ went false
    core_.contextDestroy();         // with the context still current
    renderer_.destroy();
    {
        std::lock_guard<std::mutex> lock(windowMutex_);
        windowApplied_ = windowRequested_;   // release any thread waiting in setWindow(nullptr)
    }
    windowCv_.notify_all();
    LOGI("emu thread exit");
}

}  // namespace den
