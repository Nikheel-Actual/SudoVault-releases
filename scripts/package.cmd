@echo off
rem Makes the app's installer, dist\SudoVault.msi (the same file name for every version). Installing it over an older version replaces it
rem (per user, no admin prompt, settings kept).
rem   scripts\package.cmd          runs the tests, then builds the installer for the current version
rem   scripts\package.cmd bump     first raises the version's last number (1.0.0 -> 1.0.1): do this for every
rem                                installer you hand out, since Windows only upgrades to a higher version
rem   scripts\package.cmd notest   skips the tests (can be combined: package.cmd bump notest)
rem The version is appVersion in gradle.properties, the only place it's set. Uses the vault library made by
rem scripts/build-sdk.sh. Signed update lists come from scripts/package.sh --base-url.
setlocal
set ROOT=%~dp0..
set BUMP=
set TESTS=:composeApp:desktopTest
for %%a in (%*) do (
  if /i "%%a"=="bump" set BUMP=1
  if /i "%%a"=="notest" set TESTS=
)

if defined BUMP (
  powershell -NoProfile -Command "$f='%ROOT%\gradle.properties'; $t=[IO.File]::ReadAllText($f); $t=[regex]::Replace($t,'(?m)^appVersion=(\d+)\.(\d+)\.(\d+)',{param($m) 'appVersion='+$m.Groups[1].Value+'.'+$m.Groups[2].Value+'.'+([int]$m.Groups[3].Value+1)}); [IO.File]::WriteAllText($f,$t)" || exit /b 1
)
for /f "tokens=2 delims==" %%v in ('findstr /b "appVersion=" "%ROOT%\gradle.properties"') do set VERSION=%%v
echo == packaging SudoVault %VERSION%

pushd "%ROOT%" || exit /b 1
call "%ROOT%\gradlew.bat" --console=plain %TESTS% :composeApp:collectRelease || (popd & exit /b 1)
popd

if not exist "%ROOT%\dist" mkdir "%ROOT%\dist"
copy /y "%ROOT%\composeApp\build\release\%VERSION%\SudoVault.msi" "%ROOT%\dist\SudoVault.msi" >nul || exit /b 1
echo == made %ROOT%\dist\SudoVault.msi (version %VERSION%)
