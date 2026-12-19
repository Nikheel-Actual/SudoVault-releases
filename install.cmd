@echo off
rem Builds the app from this code and installs it.
rem Needs (once): Git, Java 17 or newer (JDK), and Rust. The first run takes about 10 minutes.
rem   install.cmd            build the vault library if needed, test, build the installer and install it
rem   install.cmd -NoTest    skip the tests
rem The version number isn't changed, so the app keeps getting the normal updates.
rem To install newer code later, get the code again and run this again.
setlocal
set ROOT=%~dp0
if not exist "%ROOT%composeApp\sdk\sdk-commit.txt" (
  echo == Building the Bitwarden SDK first, a few minutes...
  call "%ROOT%scripts\update-sdk.cmd" nopause || goto :failed
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT%scripts\release.ps1" -Local -NoBump %*
if errorlevel 1 goto :failed
pause
exit /b 0

:failed
echo == install failed. The messages above say why.
pause
exit /b 1
