# 128-Bit Den

Bring-your-own-files emulator for the disc games of the 128-bit era, for Android phones, tablets, handhelds and TV.
Built on the Flycast libretro core. No BIOS, games or box art are included.

* `app/`: Kotlin/Compose app and `libdenbridge.so` (JNI, OpenGL ES presenter, AAudio, libretro frontend)
* `core-flycast/`: builds `libflycast_libretro.so` from `third_party/flycast`
* `third_party/flycast/DEN_CHANGES.txt`: what was changed in the core
* `tools/demos/`: the original demo programs and disc images used for testing and screenshots, with their source (CC0)

Everything here builds offline except for the usual Gradle downloads.

Build: open the folder in Android Studio, or double-click `build_debug.bat` on Windows.
`build_release.bat` makes the signed bundle and needs a `keystore.properties` (see `app/build.gradle.kts`).

License: GPL-2.0-or-later. Flycast is GPL-2.0-or-later; other notices are in `app/src/main/assets/licenses/`.

Testing: `uitest/` plays through the installed app on an Android emulator with the demo discs.
`den_helper.bat` (Windows) runs builds and that test unattended when `_work\next.txt` says `build`, `test` or `release`.
