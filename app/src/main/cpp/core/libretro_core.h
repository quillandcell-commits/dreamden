// =============================================================================
//  LibretroCore — platform-neutral libretro frontend ("host") for one core.
//
//  - Loads the core .so with dlopen() at runtime. The app never links the
//    GPL core at build time; it only speaks the libretro C API to it.
//  - No JNI, no GL, no Android audio in here, so the exact same code is
//    exercised by the desktop boot tests in native-tests/.
//  - libretro cores are process-wide singletons, so only one LibretroCore may
//    be live at a time (enforced).
// =============================================================================
#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "libretro.h"

namespace den {

enum class PixelFormat { RGB1555, XRGB8888, RGB565 };

// Light gun state for one port (libretro screen coordinates, -32768..32767).
struct GunState {
    int16_t x = 0, y = 0;
    bool offscreen = true;
    uint32_t buttons = 0;   // bit n = RETRO_DEVICE_ID_LIGHTGUN_n
};

struct AvInfo {
    unsigned baseWidth = 0, baseHeight = 0, maxWidth = 0, maxHeight = 0;
    float aspectRatio = 4.0f / 3.0f;
    double fps = 60.0;
    double sampleRate = 44100.0;
};

class LibretroCore {
public:
    // data == nullptr => duplicate of the previous frame (nothing changed on screen)
    using VideoSink = std::function<void(const void* data, unsigned width, unsigned height,
                                         size_t pitchBytes, PixelFormat fmt)>;
    using AudioSink = std::function<void(const int16_t* interleavedStereo, size_t frames)>;
    using LogSink   = std::function<void(int level, const char* message)>;
    using RumbleSink = std::function<void(unsigned port, bool strong, uint16_t strength)>;

    LibretroCore();
    ~LibretroCore();
    LibretroCore(const LibretroCore&) = delete;
    LibretroCore& operator=(const LibretroCore&) = delete;

    // ---- lifecycle -----------------------------------------------------------
    // libPath: full path, or a bare soname ("libpcsx_rearmed_libretro.so") on Android.
    bool open(const std::string& libPath, std::string* error);
    void setSystemDirectory(const std::string& dir) { systemDir_ = dir; }  // BIOS lives here
    void setSaveDirectory(const std::string& dir) { saveDir_ = dir; }      // memory cards
    void setOption(const std::string& key, const std::string& value);      // core options
    bool loadGame(const std::string& path, std::string* error);
    void unloadGame();
    void close();
    bool isGameLoaded() const { return gameLoaded_; }

    // ---- hardware rendering (GL). The core draws into the framebuffer returned by getFbo. ---
    // setHwCallbacks before loadGame(); contextReset/Destroy with the GL context current.
    using ProcAddress = retro_hw_get_proc_address_t;
    void setHwCallbacks(retro_hw_get_current_framebuffer_t getFbo, ProcAddress getProc) { hwGetFbo_ = getFbo; hwGetProc_ = getProc; }
    bool usesHwRender() const { return hwRequested_; }
    void contextReset();
    void contextDestroy();
    // 0..3 quarter turns counter-clockwise the frontend must apply (vertical arcade games).
    unsigned rotation() const { return rotation_; }
    void setFastForwardHint(bool on) { fastForwardHint_ = on; }

    // ---- per-frame -----------------------------------------------------------
    void runFrame();
    void reset();
    // True once the core gave up (its reason is in lastMessage()). Only leaving the game helps.
    bool stopped() const { return stopped_; }
    std::string lastMessage() { std::lock_guard<std::mutex> lock(messageMutex_); return lastMessage_; }

    // ---- input (DualShock / digital pad), thread-safe ---------------------------
    // mask bits = RETRO_DEVICE_ID_JOYPAD_* ; analog = RETRO_DEVICE_INDEX_ANALOG_*
    void setButtons(unsigned port, uint16_t mask);
    void setAnalog(unsigned port, unsigned stick, int16_t x, int16_t y);
    void setTriggers(unsigned port, int16_t l, int16_t r);   // analog L/R, 0..32767
    void setGun(unsigned port, const GunState& g);
    void setControllerType(unsigned port, unsigned device);  // RETRO_DEVICE_JOYPAD, LIGHTGUN, ...

    // Up to 4 pads: ports 0-1 normally; 0-3 are players 1-4 with a multitap on port 1.
    static constexpr unsigned kPorts = 4;

    // GameShark / Action Replay: replaces the core's whole cheat list with these codes
    // ("AAAAAAAA VVVV+AAAAAAAA VVVV" each). Emu thread only. False if the core has no cheat API.
    bool setCheats(const std::vector<std::string>& codes);

    // ---- save states ----------------------------------------------------------
    size_t serializeSize();
    bool serialize(std::vector<uint8_t>& out);
    bool unserialize(const std::vector<uint8_t>& in);

    // ---- battery memory exposed by the core (none for Flycast: it writes its VMU files itself) --
    // Load right after loadGame(); flush periodically and before unloadGame().
    bool loadSaveRam(const std::string& path);
    bool saveSaveRamIfChanged(const std::string& path);   // atomic write, only when dirty

    // ---- library ----------------------------------------------------------------
    struct DiscInfo { std::string code, title; std::vector<uint8_t> art; };
    // Reads a disc's header and label picture without starting it. 0 = ok, -1 = not a readable
    // disc, -2 = a game is open (try later). Any thread.
    static int discInfo(const std::string& libPath, const std::string& path, DiscInfo& out);

    // ---- multi-disc --------------------------------------------------------------
    unsigned discCount() const;
    unsigned currentDisc() const;
    bool swapDisc(unsigned index);   // eject -> set index -> close tray

    // ---- info / sinks --------------------------------------------------------------
    const AvInfo& avInfo() const { return av_; }
    std::string coreName() const { return coreName_; }
    std::string coreVersion() const { return coreVersion_; }
    void setVideoSink(VideoSink s) { videoSink_ = std::move(s); }
    void setAudioSink(AudioSink s) { audioSink_ = std::move(s); }
    static void setLogSink(LogSink s);
    void setRumbleSink(RumbleSink s) { rumbleSink_ = std::move(s); }

private:
    // libretro C callbacks (static, routed to the single live instance)
    static bool envCb(unsigned cmd, void* data);
    static void videoCb(const void* data, unsigned w, unsigned h, size_t pitch);
    static void audioSampleCb(int16_t l, int16_t r);
    static size_t audioBatchCb(const int16_t* data, size_t frames);
    static void inputPollCb();
    static int16_t inputStateCb(unsigned port, unsigned device, unsigned index, unsigned id);
    static void logCb(enum retro_log_level level, const char* fmt, ...);
    static bool rumbleCb(unsigned port, enum retro_rumble_effect effect, uint16_t strength);

    bool handleEnv(unsigned cmd, void* data);
    template <typename T> bool sym(T& fn, const char* name, std::string* error);
    void refreshAvInfo();

    void* handle_ = nullptr;
    bool inited_ = false;
    bool gameLoaded_ = false;
    std::atomic<bool> stopped_{false};
    std::mutex messageMutex_;
    std::string lastMessage_;
    std::string systemDir_, saveDir_, coreName_, coreVersion_;
    PixelFormat pixelFormat_ = PixelFormat::RGB1555;
    AvInfo av_;

    std::mutex optionsMutex_;
    // Values are immutable shared strings; replaced ones are retired (kept alive) because the
    // core may still hold a pointer from GET_VARIABLE while the UI changes an option live.
    std::map<std::string, std::shared_ptr<const std::string>> options_;
    std::vector<std::shared_ptr<const std::string>> retiredOptions_;
    bool optionsDirty_ = false;

    std::mutex inputMutex_;
    uint16_t buttons_[kPorts] = {};
    int16_t analog_[kPorts][2][2] = {};  // [port][stick][axis]
    uint16_t polledButtons_[kPorts] = {};
    int16_t polledAnalog_[kPorts][2][2] = {};
    int16_t triggers_[kPorts][2] = {}, polledTriggers_[kPorts][2] = {};
    GunState gun_[kPorts], polledGun_[kPorts];

    retro_hw_render_callback hw_{};
    retro_hw_get_current_framebuffer_t hwGetFbo_ = nullptr;
    ProcAddress hwGetProc_ = nullptr;
    bool hwRequested_ = false, contextAlive_ = false;
    unsigned rotation_ = 0;
    std::atomic<bool> fastForwardHint_{false};

    retro_disk_control_callback diskCb_{};
    retro_disk_control_ext_callback diskExtCb_{};
    bool hasDiskCb_ = false;

    VideoSink videoSink_;
    AudioSink audioSink_;
    RumbleSink rumbleSink_;
    std::vector<uint8_t> sramSnapshot_;

    // core function table
    void (*retro_init_)() = nullptr;
    void (*retro_deinit_)() = nullptr;
    unsigned (*retro_api_version_)() = nullptr;
    void (*retro_get_system_info_)(retro_system_info*) = nullptr;
    void (*retro_get_system_av_info_)(retro_system_av_info*) = nullptr;
    void (*retro_set_environment_)(retro_environment_t) = nullptr;
    void (*retro_set_video_refresh_)(retro_video_refresh_t) = nullptr;
    void (*retro_set_audio_sample_)(retro_audio_sample_t) = nullptr;
    void (*retro_set_audio_sample_batch_)(retro_audio_sample_batch_t) = nullptr;
    void (*retro_set_input_poll_)(retro_input_poll_t) = nullptr;
    void (*retro_set_input_state_)(retro_input_state_t) = nullptr;
    void (*retro_set_controller_port_device_)(unsigned, unsigned) = nullptr;
    void (*retro_reset_)() = nullptr;
    void (*retro_cheat_reset_)() = nullptr;                              // optional
    void (*retro_cheat_set_)(unsigned, bool, const char*) = nullptr;     // optional
    void (*retro_run_)() = nullptr;
    size_t (*retro_serialize_size_)() = nullptr;
    bool (*retro_serialize_)(void*, size_t) = nullptr;
    bool (*retro_unserialize_)(const void*, size_t) = nullptr;
    bool (*retro_load_game_)(const retro_game_info*) = nullptr;
    void (*retro_unload_game_)() = nullptr;
    void* (*retro_get_memory_data_)(unsigned) = nullptr;
    size_t (*retro_get_memory_size_)(unsigned) = nullptr;
};

}  // namespace den
