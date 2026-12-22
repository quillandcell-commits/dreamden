// OpenGL ES 3 for the emulation thread: owns the EGL context, the framebuffer the core draws
// into, and the pass that shows it (aspect-correct, rotated, optionally filtered) on screen.
//
// The context lives on a 1x1 pbuffer whenever there is no window (app in background, rotation
// in progress), so the core's GL objects survive and context_reset runs once per context.
#pragma once
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <android/native_window.h>
#include <cstdint>
#include <vector>

namespace den {

class GlRenderer {
public:
    ~GlRenderer() { destroy(); }

    bool init();                          // context + programs, current on the calling thread
    bool attach(ANativeWindow* window);   // takes its own reference
    void detachSurface();                 // window gone; context stays current on the pbuffer
    void destroy();
    bool hasSurface() const { return surface_ != EGL_NO_SURFACE; }
    bool contextLost() const { return lost_; }
    // The attached window with an extra reference (caller releases), or null.
    ANativeWindow* takeWindow() { if (window_) ANativeWindow_acquire(window_); return window_; }

    // ---- target for the core ----
    bool ensureTarget(unsigned w, unsigned h);   // grows only; keeps the picture's size separate
    GLuint framebuffer() const { return fbo_; }
    void setFrame(unsigned w, unsigned h) { frameW_ = w; frameH_ = h; }
    static void (*procAddress(const char* name))();

    // ---- presentation ----
    void draw(float aspect, bool smooth, unsigned rotation);
    void setShader(int mode) { shader_ = mode; }        // 0 none, 1 scanlines, 2 CRT, 3 sharpen
    void setAspectMode(int mode) { aspectMode_ = mode; } // 0 original, 1 stretch, 2 integer
    // Where the picture is inside the surface, as fractions 0..1 (for light-gun aiming).
    void pictureRect(float out[4]) const { for (int i = 0; i < 4; ++i) out[i] = rect_[i]; }

    // Current frame as 0xAARRGGBB, scaled down to at most maxW wide, upright.
    bool readback(unsigned maxW, unsigned rotation, float aspect, std::vector<uint32_t>& out, unsigned& w, unsigned& h);

private:
    bool initGl();
    void resetState();
    void drawQuad(unsigned rotation, bool flipY, int mode, bool smooth, float outW, float outH);

    EGLDisplay display_ = EGL_NO_DISPLAY;
    EGLContext context_ = EGL_NO_CONTEXT;
    EGLSurface surface_ = EGL_NO_SURFACE, pbuffer_ = EGL_NO_SURFACE;
    EGLConfig config_ = nullptr;
    ANativeWindow* window_ = nullptr;
    bool lost_ = false;

    GLuint program_ = 0, vao_ = 0, vbo_ = 0;
    GLuint fbo_ = 0, color_ = 0, depth_ = 0;
    GLint uScale_ = -1, uMode_ = -1, uSrc_ = -1, uOut_ = -1, uRot_ = -1, uFlip_ = -1;
    unsigned texW_ = 0, texH_ = 0, frameW_ = 0, frameH_ = 0;
    int shader_ = 0, aspectMode_ = 0;
    float rect_[4] = {0, 0, 1, 1};
};

}  // namespace den
