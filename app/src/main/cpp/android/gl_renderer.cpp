#include "gl_renderer.h"
#include <EGL/eglext.h>
#include <android/log.h>
#include <dlfcn.h>
#include <algorithm>
#include <cmath>

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "den-gl", __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "den-gl", __VA_ARGS__)

#ifndef EGL_OPENGL_ES3_BIT_KHR
#define EGL_OPENGL_ES3_BIT_KHR 0x40
#endif

namespace den {
namespace {
const char* kVs = R"(#version 300 es
layout(location = 0) in vec2 aPos;
uniform int uRot;        // quarter turns counter-clockwise
uniform bool uFlip;      // true when drawing into a texture that is read back top row first
out vec2 vUv;            // 0..1 across the game frame, origin bottom-left like the core's FBO
void main() {
    vec2 p = aPos;       // -1..1
    gl_Position = vec4(p.x, uFlip ? -p.y : p.y, 0.0, 1.0);
    // Rotate the picture by uRot quarter turns = look up the frame turned the other way.
    if (uRot == 1) p = vec2(p.y, -p.x);
    else if (uRot == 2) p = -p;
    else if (uRot == 3) p = vec2(-p.y, p.x);
    vUv = p * 0.5 + 0.5;
}
)";
const char* kFs = R"(#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uScale;     // fraction of the texture holding the frame
uniform int uMode;       // 0 none, 1 scanlines, 2 CRT, 3 sharpen
uniform vec2 uSrc;       // frame size in rendered pixels
uniform vec2 uOut;       // viewport size in screen pixels
out vec4 color;

vec3 fetch(vec2 uv) {
    vec2 half_ = 0.5 / uSrc;                       // never sample past the frame inside the texture
    return texture(uTex, clamp(uv, half_, 1.0 - half_) * uScale).rgb;
}

void main() {
    vec2 uv = vUv;
    if (uMode == 2) {                              // gentle barrel curvature
        vec2 cc = uv - 0.5;
        uv = 0.5 + cc * (1.0 + 0.10 * dot(cc, cc));
        if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) { color = vec4(0.0, 0.0, 0.0, 1.0); return; }
    }
    vec3 c = fetch(uv);
    if (uMode == 3) {                              // unsharp mask
        vec2 px = 1.0 / uSrc;
        vec3 n = fetch(uv + vec2(0.0, px.y)) + fetch(uv - vec2(0.0, px.y)) + fetch(uv + vec2(px.x, 0.0)) + fetch(uv - vec2(px.x, 0.0));
        c = c + (c - n * 0.25) * 0.6;
    }
    if ((uMode == 1 || uMode == 2) && uOut.y >= 480.0) {   // only when there's room to draw the lines
        float lines = 240.0;                       // the look of a 240-line picture at any resolution
        float f = fract(uv.y * lines);
        float scan = 1.0 - (uMode == 2 ? 0.45 : 0.32) * pow(abs(f - 0.5) * 2.0, 2.0);
        c *= scan * (uMode == 2 ? 1.18 : 1.10);    // compensate the lost brightness
    }
    if (uMode == 2) {
        int col = int(mod(gl_FragCoord.x, 3.0));   // aperture-grille style RGB mask
        vec3 mask = col == 0 ? vec3(1.0, 0.82, 0.82) : col == 1 ? vec3(0.82, 1.0, 0.82) : vec3(0.82, 0.82, 1.0);
        c *= mask;
        vec2 v = vUv * (1.0 - vUv.yx);
        c *= clamp(pow(v.x * v.y * 18.0, 0.18), 0.0, 1.0);   // vignette
    }
    color = vec4(clamp(c, 0.0, 1.0), 1.0);
}
)";

GLuint compile(GLenum type, const char* src) {
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) { char log[512]; glGetShaderInfoLog(s, sizeof log, nullptr, log); LOGE("shader: %s", log); }
    return s;
}
}  // namespace

void (*GlRenderer::procAddress(const char* name))() {
    // Core GLES entry points are not guaranteed through eglGetProcAddress on older Android
    // versions, so ask the GLES library itself first.
    static void* gles = dlopen("libGLESv3.so", RTLD_NOW | RTLD_LOCAL);
    if (gles) if (void* p = dlsym(gles, name)) return reinterpret_cast<void (*)()>(p);
    return reinterpret_cast<void (*)()>(eglGetProcAddress(name));
}

bool GlRenderer::init() {
    if (context_ != EGL_NO_CONTEXT) return true;
    display_ = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (display_ == EGL_NO_DISPLAY || !eglInitialize(display_, nullptr, nullptr)) { LOGE("eglInitialize failed"); return false; }
    const EGLint attrs[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR, EGL_SURFACE_TYPE, EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
                            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
    EGLint n = 0;
    if (!eglChooseConfig(display_, attrs, &config_, 1, &n) || n < 1) { LOGE("no EGL config"); return false; }
    // Highest first: the core uses 3.1/3.2 features (per-pixel sorting, faster uploads) when present.
    for (int minor = 2; minor >= 0 && context_ == EGL_NO_CONTEXT; --minor) {
        const EGLint ctx[] = {EGL_CONTEXT_MAJOR_VERSION_KHR, 3, EGL_CONTEXT_MINOR_VERSION_KHR, minor, EGL_NONE};
        context_ = eglCreateContext(display_, config_, EGL_NO_CONTEXT, ctx);
    }
    if (context_ == EGL_NO_CONTEXT) {
        const EGLint ctx[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
        context_ = eglCreateContext(display_, config_, EGL_NO_CONTEXT, ctx);
    }
    if (context_ == EGL_NO_CONTEXT) { LOGE("eglCreateContext failed 0x%x", eglGetError()); return false; }
    const EGLint pb[] = {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE};
    pbuffer_ = eglCreatePbufferSurface(display_, config_, pb);
    if (pbuffer_ == EGL_NO_SURFACE || !eglMakeCurrent(display_, pbuffer_, pbuffer_, context_)) {
        LOGE("pbuffer failed 0x%x", eglGetError());
        return false;
    }
    lost_ = false;
    LOGI("%s / %s", glGetString(GL_RENDERER), glGetString(GL_VERSION));
    return initGl();
}

bool GlRenderer::initGl() {
    program_ = glCreateProgram();
    GLuint vs = compile(GL_VERTEX_SHADER, kVs), fs = compile(GL_FRAGMENT_SHADER, kFs);
    glAttachShader(program_, vs);
    glAttachShader(program_, fs);
    glLinkProgram(program_);
    glDeleteShader(vs);
    glDeleteShader(fs);
    GLint ok = 0;
    glGetProgramiv(program_, GL_LINK_STATUS, &ok);
    if (!ok) { LOGE("present program failed to link"); return false; }
    uScale_ = glGetUniformLocation(program_, "uScale");
    uMode_ = glGetUniformLocation(program_, "uMode");
    uSrc_ = glGetUniformLocation(program_, "uSrc");
    uOut_ = glGetUniformLocation(program_, "uOut");
    uRot_ = glGetUniformLocation(program_, "uRot");
    uFlip_ = glGetUniformLocation(program_, "uFlip");
    const float quad[] = {-1, -1, 1, -1, -1, 1, 1, 1};
    glGenVertexArrays(1, &vao_);
    glBindVertexArray(vao_);
    glGenBuffers(1, &vbo_);
    glBindBuffer(GL_ARRAY_BUFFER, vbo_);
    glBufferData(GL_ARRAY_BUFFER, sizeof quad, quad, GL_STATIC_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 8, nullptr);
    glBindVertexArray(0);
    glBindBuffer(GL_ARRAY_BUFFER, 0);
    return true;
}

bool GlRenderer::ensureTarget(unsigned w, unsigned h) {
    GLint maxTex = 4096;
    glGetIntegerv(GL_MAX_TEXTURE_SIZE, &maxTex);
    w = std::min(std::max(w, texW_), unsigned(maxTex));
    h = std::min(std::max(h, texH_), unsigned(maxTex));
    if (fbo_ && w == texW_ && h == texH_) return true;
    if (color_) glDeleteTextures(1, &color_);
    if (depth_) glDeleteRenderbuffers(1, &depth_);
    if (!fbo_) glGenFramebuffers(1, &fbo_);
    glActiveTexture(GL_TEXTURE0);
    glGenTextures(1, &color_);
    glBindTexture(GL_TEXTURE_2D, color_);
    glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, GLsizei(w), GLsizei(h));
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glGenRenderbuffers(1, &depth_);
    glBindRenderbuffer(GL_RENDERBUFFER, depth_);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, GLsizei(w), GLsizei(h));
    glBindFramebuffer(GL_FRAMEBUFFER, fbo_);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color_, 0);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, depth_);
    const bool ok = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
    glDisable(GL_SCISSOR_TEST);
    glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glClearColor(0, 0, 0, 1);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT);
    glBindRenderbuffer(GL_RENDERBUFFER, 0);
    glBindTexture(GL_TEXTURE_2D, 0);
    texW_ = w;
    texH_ = h;
    if (!ok) LOGE("render target %ux%u incomplete", w, h);
    return ok;
}

bool GlRenderer::attach(ANativeWindow* window) {
    if (context_ == EGL_NO_CONTEXT || !window) return false;
    detachSurface();
    window_ = window;
    ANativeWindow_acquire(window_);
    surface_ = eglCreateWindowSurface(display_, config_, window_, nullptr);
    if (surface_ == EGL_NO_SURFACE || !eglMakeCurrent(display_, surface_, surface_, context_)) {
        LOGE("window surface failed 0x%x", eglGetError());
        detachSurface();
        return false;
    }
    eglSwapInterval(display_, 0);  // the emulator paces itself; never block on vsync here
    return true;
}

void GlRenderer::detachSurface() {
    if (context_ != EGL_NO_CONTEXT) eglMakeCurrent(display_, pbuffer_, pbuffer_, context_);
    if (surface_ != EGL_NO_SURFACE) eglDestroySurface(display_, surface_);
    surface_ = EGL_NO_SURFACE;
    if (window_) { ANativeWindow_release(window_); window_ = nullptr; }
}

void GlRenderer::destroy() {
    if (display_ == EGL_NO_DISPLAY) return;
    detachSurface();
    eglMakeCurrent(display_, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if (pbuffer_ != EGL_NO_SURFACE) eglDestroySurface(display_, pbuffer_);
    if (context_ != EGL_NO_CONTEXT) eglDestroyContext(display_, context_);
    // No eglTerminate: the display is shared with the app's own UI renderer in this process.
    display_ = EGL_NO_DISPLAY;
    context_ = EGL_NO_CONTEXT;
    pbuffer_ = EGL_NO_SURFACE;
    program_ = vao_ = vbo_ = fbo_ = color_ = depth_ = 0;
    texW_ = texH_ = 0;
}

// The core leaves its own state behind; set everything this pass depends on.
void GlRenderer::resetState() {
    glDisable(GL_BLEND);
    glDisable(GL_DEPTH_TEST);
    glDisable(GL_STENCIL_TEST);
    glDisable(GL_SCISSOR_TEST);
    glDisable(GL_CULL_FACE);
    glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glActiveTexture(GL_TEXTURE0);
    glBindSampler(0, 0);
}

void GlRenderer::drawQuad(unsigned rotation, bool flipY, int mode, bool smooth, float outW, float outH) {
    glUseProgram(program_);
    glBindTexture(GL_TEXTURE_2D, color_);
    const GLint filter = smooth ? GL_LINEAR : GL_NEAREST;
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
    glUniform2f(uScale_, float(frameW_) / float(texW_), float(frameH_) / float(texH_));
    glUniform1i(uMode_, mode);
    glUniform2f(uSrc_, float(frameW_), float(frameH_));
    glUniform2f(uOut_, outW, outH);
    glUniform1i(uRot_, GLint(rotation));
    glUniform1i(uFlip_, flipY ? 1 : 0);
    glBindVertexArray(vao_);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    glBindVertexArray(0);
    glUseProgram(0);
    glBindTexture(GL_TEXTURE_2D, 0);
}

void GlRenderer::draw(float aspect, bool smooth, unsigned rotation) {
    if (!hasSurface()) return;
    EGLint sw = 0, sh = 0;
    eglQuerySurface(display_, surface_, EGL_WIDTH, &sw);
    eglQuerySurface(display_, surface_, EGL_HEIGHT, &sh);
    if (sw <= 0 || sh <= 0) return;
    resetState();
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glViewport(0, 0, sw, sh);
    glClearColor(0, 0, 0, 1);
    glClear(GL_COLOR_BUFFER_BIT);
    if (frameW_ && texW_) {
        if (!(aspect > 0.1f && aspect < 10.f)) aspect = 4.f / 3.f;
        int vw = sw, vh = sh;
        if (aspectMode_ != 1) {
            vh = int(std::lround(sw / aspect));
            if (vh > sh) { vh = sh; vw = int(std::lround(sh * aspect)); }
            if (aspectMode_ == 2) {   // whole multiples of the console's 480 lines
                const int k = sh / 480, iw = int(k * 480 * aspect);
                if (k >= 1 && iw <= sw) { vh = k * 480; vw = iw; }
            }
        }
        const int x = (sw - vw) / 2, y = (sh - vh) / 2;
        rect_[0] = float(x) / sw; rect_[1] = float(y) / sh; rect_[2] = float(vw) / sw; rect_[3] = float(vh) / sh;
        glViewport(x, y, vw, vh);
        drawQuad(rotation, false, shader_, smooth, float(vw), float(vh));
    }
    if (!eglSwapBuffers(display_, surface_)) {
        const EGLint err = eglGetError();
        LOGE("eglSwapBuffers failed 0x%x", err);
        if (err == EGL_CONTEXT_LOST) lost_ = true;           // the session rebuilds everything
        else if (err == EGL_BAD_SURFACE || err == EGL_BAD_NATIVE_WINDOW) detachSurface();
    }
}

bool GlRenderer::readback(unsigned maxW, unsigned rotation, float aspect, std::vector<uint32_t>& out, unsigned& w, unsigned& h) {
    if (!frameW_ || !texW_ || context_ == EGL_NO_CONTEXT) return false;
    if (!(aspect > 0.1f && aspect < 10.f)) aspect = 4.f / 3.f;
    w = aspect >= 1.f ? maxW : unsigned(maxW * aspect);
    h = unsigned(w / aspect);
    w &= ~1u; h &= ~1u;
    if (!w || !h) return false;
    GLuint tex = 0, fb = 0;
    resetState();
    glGenTextures(1, &tex);
    glBindTexture(GL_TEXTURE_2D, tex);
    glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, GLsizei(w), GLsizei(h));
    glGenFramebuffers(1, &fb);
    glBindFramebuffer(GL_FRAMEBUFFER, fb);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
    glViewport(0, 0, GLsizei(w), GLsizei(h));
    drawQuad(rotation, true, 0, true, float(w), float(h));
    out.resize(size_t(w) * h);
    glPixelStorei(GL_PACK_ALIGNMENT, 4);
    glPixelStorei(GL_PACK_ROW_LENGTH, 0);
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
    glReadPixels(0, 0, GLsizei(w), GLsizei(h), GL_RGBA, GL_UNSIGNED_BYTE, out.data());
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glDeleteFramebuffers(1, &fb);
    glDeleteTextures(1, &tex);
    for (auto& p : out) p = 0xFF000000u | ((p & 0xFF) << 16) | (p & 0xFF00) | ((p >> 16) & 0xFF);
    return glGetError() == GL_NO_ERROR;
}

}  // namespace den
