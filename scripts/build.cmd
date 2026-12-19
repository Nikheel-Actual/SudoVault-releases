@echo off
rem Builds the app for Windows: composeApp\build\compose\binaries\main\app\SudoVault\SudoVault.exe, with its own Java
rem runtime beside it, so it runs without installing. Uses the vault library made by scripts/build-sdk.sh.
setlocal
set ROOT=%~dp0..
pushd "%ROOT%" || exit /b 1
call "%ROOT%\gradlew.bat" --console=plain :composeApp:createDistributable || (popd & exit /b 1)
popd
echo == built %ROOT%\composeApp\build\compose\binaries\main\app\SudoVault\SudoVault.exe
