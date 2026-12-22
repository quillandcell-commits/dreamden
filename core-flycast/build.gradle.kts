// :core-flycast: Flycast libretro core (GPL-2.0-or-later), native only -> libflycast_libretro.so
plugins {
    id("com.android.library")
}

android {
    namespace = "com.quillandcell.den128.core.flycast"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        ndk {
            // arm64 = real devices; x86_64 = the Android Studio emulator
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                // Optimised even in debug builds: an unoptimised core is far too slow to test with.
                arguments += listOf("-DANDROID_STL=c++_shared", "-DCMAKE_BUILD_TYPE=RelWithDebInfo")
                targets += "flycast_libretro"
            }
        }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
            buildStagingDirectory = rootProject.file(".n")   // short: Windows paths stop at 260 characters
        }
    }
}
