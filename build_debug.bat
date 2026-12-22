@echo off
cd /d "%~dp0"
if not exist _work mkdir _work
set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
>_work\status_debug.txt echo RUNNING
echo Building 128-Bit Den (debug). This window closes by itself.
call gradlew.bat --console=plain :app:assembleDebug :app:testDebugUnitTest > _work\build_debug.log 2>&1
>_work\status_debug.txt echo DONE %ERRORLEVEL%
