@echo off
rem Test version + unit tests. Called by den_helper.bat.
echo %TIME% building the test version...
>_work\helper.txt echo BUILDING
>_work\status_debug.txt echo RUNNING
call gradlew.bat --console=plain :app:assembleDebug :app:testDebugUnitTest :uitest:assembleDebug :app:assembleRelease > _work\build_debug.log 2>&1
>_work\status_debug.txt echo DONE %ERRORLEVEL%
exit /b
