@echo off
cd /d "%~dp0"
if not exist _work mkdir _work
set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
>_work\status_release.txt echo RUNNING
echo Building 128-Bit Den (release). This window closes by itself.
call gradlew.bat --console=plain :app:bundleRelease > _work\build_release.log 2>&1
>_work\status_release.txt echo DONE %ERRORLEVEL%
