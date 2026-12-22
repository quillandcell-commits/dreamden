@echo off
rem Runs the app on its own emulator. Called by den_helper.bat.
echo %TIME% testing on this app's own hidden emulator...
>_work\helper.txt echo TESTING
>_work\status_test.txt echo RUNNING
>_work\run.log echo start
rem This app gets its own virtual phone in _work\avd, so emulators used by other projects are left alone.
set "ANDROID_AVD_HOME=%CD%\_work\avd"
if not exist _work\avd\den128.avd\config.ini (
  if not exist _work\avd\den128.avd mkdir _work\avd\den128.avd
  dir /b "%USERPROFILE%\.android\avd" >> _work\run.log 2>&1
  for /f "usebackq tokens=1* delims==" %%a in ("%USERPROFILE%\.android\avd\Medium_Phone_API_37.0.ini") do if "%%a"=="path" copy "%%b\config.ini" _work\avd\den128.avd\config.ini >> _work\run.log 2>&1
  >_work\avd\den128.ini echo avd.ini.encoding=UTF-8
  >>_work\avd\den128.ini echo path=%CD%\_work\avd\den128.avd
  >>_work\avd\den128.ini echo path.rel=avd\den128.avd
)
"%ADB%" -s %DEV% get-state >nul 2>&1
if errorlevel 1 start "" /b "%SDK%\emulator\emulator.exe" -avd den128 -port 5586 -no-window -no-audio -no-boot-anim -no-snapshot -gpu host > _work\emulator.log 2>&1
set TRIES=0
:wait
set /a TRIES+=1
if %TRIES% GTR 60 (
  >_work\status_test.txt echo DONE no emulator
  exit /b
)
timeout /t 4 /nobreak >nul
findstr /b "FATAL" _work\emulator.log >nul 2>&1 && set TRIES=99
"%ADB%" -s %DEV% shell getprop sys.boot_completed > _work\boot.txt 2>nul
findstr /b "1" _work\boot.txt >nul || goto wait
echo booted after %TRIES% tries >> _work\run.log
set "VAR=debug"
set "CLS=DeviceTest"
if exist _work\class.txt set /p CLS=<_work\class.txt
if exist _work\variant.txt set /p VAR=<_work\variant.txt
"%ADB%" -s %DEV% uninstall com.quillandcell.dreamden.test >> _work\run.log 2>&1
"%ADB%" -s %DEV% uninstall com.quillandcell.dreamden >> _work\run.log 2>&1
"%ADB%" -s %DEV% install -r app\build\outputs\apk\%VAR%\app-%VAR%.apk >> _work\run.log 2>&1
"%ADB%" -s %DEV% install -r -g uitest\build\outputs\apk\debug\uitest-debug.apk >> _work\run.log 2>&1
"%ADB%" -s %DEV% shell mkdir -p /sdcard/Download/DenDemos >> _work\run.log 2>&1
"%ADB%" -s %DEV% push tools\demos\discs /sdcard/Download/DenDemos/ >> _work\run.log 2>&1
"%ADB%" -s %DEV% push tools\demos\format-tests /sdcard/Download/DenDemos/ >> _work\run.log 2>&1
"%ADB%" -s %DEV% shell rm -rf /sdcard/Download/DenStore >> _work\run.log 2>&1
rem A copy of our own demo under a name the cover list knows: checks the online lookup. Removed again below, never photographed.
"%ADB%" -s %DEV% shell mkdir -p /sdcard/Download/DenOnline >> _work\run.log 2>&1
"%ADB%" -s %DEV% push "tools\demos\discs\Sunset Circuit.elf" /sdcard/Download/DenOnline/crazy_taxi.elf >> _work\run.log 2>&1
"%ADB%" -s %DEV% push tools\demos\store /sdcard/Download/DenStore/ >> _work\run.log 2>&1
rem One dummy game per file type, made by tools\demos\matrix.py. Only the "formats" test looks at them.
"%ADB%" -s %DEV% shell mkdir -p /sdcard/Android/data/com.quillandcell.den128.uitest/files >> _work\run.log 2>&1
if exist _work\DenFormats "%ADB%" -s %DEV% shell rm -rf /sdcard/Download/DenFormats >> _work\run.log 2>&1
if exist _work\DenFormats "%ADB%" -s %DEV% push _work\DenFormats /sdcard/Download/ >> _work\run.log 2>&1
if exist _work\DenFormats "%ADB%" -s %DEV% push _work\DenFormats\titles.txt /sdcard/Android/data/com.quillandcell.den128.uitest/files/titles.txt >> _work\run.log 2>&1
"%ADB%" -s %DEV% logcat -G 16M >> _work\run.log 2>&1
"%ADB%" -s %DEV% logcat -c >> _work\run.log 2>&1
"%ADB%" -s %DEV% shell am instrument -w -e class com.quillandcell.den128.uitest.%CLS% com.quillandcell.den128.uitest/androidx.test.runner.AndroidJUnitRunner > _work\instrument.log 2>&1
"%ADB%" -s %DEV% logcat -d > _work\logcat.txt 2>&1
"%ADB%" -s %DEV% shell rm -rf /sdcard/Download/DenOnline >> _work\run.log 2>&1
"%ADB%" -s %DEV% pull /sdcard/Android/data/com.quillandcell.den128.uitest/files/shots _work\ >> _work\run.log 2>&1
>_work\status_test.txt echo DONE
exit /b
