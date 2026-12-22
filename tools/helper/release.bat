@echo off
rem Signed bundle. Called by den_helper.bat.
echo %TIME% building the release bundle...
>_work\helper.txt echo RELEASING
>_work\status_release.txt echo RUNNING
call gradlew.bat --console=plain :app:bundleRelease > _work\build_release.log 2>&1
>_work\status_release.txt echo DONE %ERRORLEVEL%
exit /b
