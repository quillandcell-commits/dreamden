# =============================================================================
#  libdenbridge.so — the app's own native code:
#  libretro frontend, OpenGL ES presenter, AAudio output, JNI.
#  It talks to the core (libflycast_libretro.so, built by :core-flycast) only
#  through dlopen() + the MIT-licensed libretro.h API.
# =============================================================================
cmake_minimum_required(VERSION 3.22.1)
project(denbridge CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(denbridge SHARED
    core/libretro_core.cpp
    core/vfs.cpp
    core/rewind.cpp
    android/aaudio_output.cpp
    android/gl_renderer.cpp
    android/emu_session.cpp
    android/jni_bridge.cpp
    android/jni_vfs.cpp)

target_include_directories(denbridge PRIVATE include core)
target_compile_options(denbridge PRIVATE -Wall -Wextra -Wno-unused-parameter -fvisibility=hidden)
target_link_options(denbridge PRIVATE "-Wl,-z,max-page-size=16384")  # 16 KB pages (Play requirement)
target_link_libraries(denbridge PRIVATE android log EGL GLESv3 aaudio dl z)
