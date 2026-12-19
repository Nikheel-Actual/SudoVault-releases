@echo off
rem Updates the built-in vault library to its newest code and rebuilds it (a few minutes).
rem This also raises the version the app tells the server, so the server keeps accepting it.
rem Do this about once a month, then run scripts\update.cmd (this computer) or scripts\release.cmd (everyone).
setlocal
set ROOT=%~dp0..
set BASH=%ProgramFiles%\Git\bin\bash.exe
if not exist "%BASH%" (
  echo == Git Bash not found at %BASH%. Install Git for Windows.
  pause
  exit /b 1
)
"%BASH%" -c "set -e; cd \"$(cygpath -u '%ROOT%')\"; if [ ! -d third_party/sdk-internal ]; then git clone --depth 1 https://github.com/bitwarden/sdk-internal third_party/sdk-internal; else git -C third_party/sdk-internal fetch --depth 1 origin main && git -C third_party/sdk-internal -c advice.detachedHead=false checkout --detach FETCH_HEAD; fi; echo \"== SDK at $(git -C third_party/sdk-internal log -1 --format='%%h (%%cs)')\"; bash scripts/build-sdk.sh desktop"
set RC=%ERRORLEVEL%
if "%RC%"=="0" echo == SDK updated.
rem Also refresh the built-in list of account-deletion pages. If this fails, nothing changes.
if "%RC%"=="0" call "%ROOT%\gradlew.bat" -q -p "%ROOT%" :composeApp:updateJustDeleteMe || echo == Couldn't refresh the account-deletion list; the current one stays.
rem And the built-in list of domain endings (like co.uk).
if "%RC%"=="0" call "%ROOT%\gradlew.bat" -q -p "%ROOT%" :composeApp:updatePublicSuffixList || echo == Couldn't refresh the Public Suffix List; the current one stays.
if not "%RC%"=="0" echo == SDK update failed, exit code %RC%.
rem install.cmd runs this with "nopause", so it doesn't wait for a key press.
if /i not "%1"=="nopause" pause
exit /b %RC%
