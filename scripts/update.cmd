@echo off
rem Updates the app on this computer from the code: raises the version (1.0.1 -> 1.0.2), runs the tests,
rem builds dist\SudoVault.msi and installs it over the old one (settings kept). Nothing goes online.
rem The version is only raised on the computer that has the update signing key. Anywhere else it
rem stays the same, like install.cmd, so the app still gets the normal updates.
rem   scripts\update.cmd           the usual way
rem   scripts\update.cmd -NoTest   skip the tests
rem To publish an update for other devices instead, use scripts\release.cmd.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0release.ps1" -Local %*
set RC=%ERRORLEVEL%
if not "%RC%"=="0" echo == update failed (exit %RC%)
pause
exit /b %RC%
