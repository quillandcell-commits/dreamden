@echo off
rem Keeps this project building overnight. Double-click once and leave the window open; close it to stop.
rem It only ever does three fixed jobs for THIS project, when _work\next.txt names one:
rem   build = test version + unit tests     test = run the app on its own hidden Android emulator
rem   release = signed bundle for Google Play
setlocal
cd /d "%~dp0"
title 128-Bit Den build helper
if not exist _work mkdir _work
set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "SDK=%LOCALAPPDATA%\Android\Sdk"
set "ADB=%SDK%\platform-tools\adb.exe"
set "DEV=emulator-5586"
set "ANDROID_SERIAL=%DEV%"
echo 128-Bit Den build helper. Leave this window open. Close it to stop.
>_work\helper.txt echo WAITING
:loop
if not exist _work\next.txt (
  timeout /t 5 /nobreak >nul
  goto loop
)
set "JOB="
set /p JOB=<_work\next.txt
del _work\next.txt
if /i "%JOB%"=="build" call tools\helper\build.bat
if /i "%JOB%"=="test" call tools\helper\test.bat
if /i "%JOB%"=="release" call tools\helper\release.bat
rem a one-off step kept in _work (not part of the project)
if /i "%JOB%"=="extra" if exist _work\extra.bat call _work\extra.bat
if /i "%JOB%"=="stop" goto end
>_work\helper.txt echo WAITING
goto loop
:end
"%ADB%" -s %DEV% emu kill >nul 2>&1
>_work\helper.txt echo STOPPED
