# =============================================================================
#  Flycast libretro core -> libflycast_libretro.so  (GPL-2.0-or-later)
#  Upstream source with a few documented changes: third_party/flycast, DEN_CHANGES.txt
#  OpenGL ES only; nothing that goes online is switched on by the app.
# =============================================================================
cmake_minimum_required(VERSION 3.22.1)
project(core_flycast C CXX)
set(LIBRETRO ON CACHE BOOL "" FORCE)
set(USE_VULKAN OFF CACHE BOOL "" FORCE)
set(USE_OPENMP OFF CACHE BOOL "" FORCE)      # avoids shipping a second runtime; 16 KB page safe
set(USE_BREAKPAD OFF CACHE BOOL "" FORCE)
set(USE_DISCORD OFF CACHE BOOL "" FORCE)
set(USE_LUA OFF CACHE BOOL "" FORCE)
set(ENABLE_CTEST OFF CACHE BOOL "" FORCE)
get_filename_component(FLYCAST_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/flycast" ABSOLUTE)
add_subdirectory("${FLYCAST_ROOT}" f)   # short build folder names: Windows paths stop at 260 characters
# Android only installs libraries named lib*.so
set_target_properties(flycast_libretro PROPERTIES PREFIX "lib")
target_link_options(flycast_libretro PRIVATE "-Wl,-z,max-page-size=16384")
target_compile_options(flycast_libretro PRIVATE -w)
if(ANDROID)
    # ASharedMemory_create lives here. Without it the core falls back to slow memory access.
    target_link_libraries(flycast_libretro PRIVATE android)
endif()
