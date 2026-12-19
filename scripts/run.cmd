@echo off
rem Runs the app from the code as it is now: builds what changed and opens it. No installer, no version change.
rem   scripts\run.cmd        from the code (the quick way to try a change)
rem   scripts\run.cmd built  the last build (scripts\build.cmd), as installed users get it
setlocal
set ROOT=%~dp0..
if /i "%1"=="built" (
  start "" "%ROOT%\composeApp\build\compose\binaries\main\app\SudoVault\SudoVault.exe"
  exit /b 0
)
pushd "%ROOT%" || exit /b 1
call "%ROOT%\gradlew.bat" --console=plain :composeApp:run
popd
