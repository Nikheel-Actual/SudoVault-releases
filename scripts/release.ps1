# Builds the app's installer, then either publishes it online (the default) or installs it here (-Local).
# scripts\release.cmd, scripts\update.cmd and install.cmd run this; see them for how to use it.
param(
    [Parameter(Position = 0)][string]$Notes = "",
    [switch]$NoBump,
    [switch]$NoTest,
    [switch]$Local
)
# Not "Stop", because PowerShell treats other tools' warning text as errors. Each tool's exit code is checked instead.
$Root = Split-Path -Parent $PSScriptRoot
$Props = Join-Path $Root "gradle.properties"
$KeyFile = Join-Path $env:USERPROFILE ".sudopersona-release\update-signing-key.p8"

function Fail($msg) { Write-Host "== $msg" -ForegroundColor Red; exit 1 }
function Step($msg) { Write-Host "== $msg" -ForegroundColor Cyan }
function Get-Prop($name) {
    $line = Select-String -Path $Props -Pattern "^$name=(.*)$" | Select-Object -First 1
    if ($line) { $line.Matches[0].Groups[1].Value.Trim() } else { "" }
}
function Set-Prop($name, $value) {
    $t = [IO.File]::ReadAllText($Props)
    $t = [regex]::Replace($t, "(?m)^$name=.*$", { param($m) "$name=$value" })
    [IO.File]::WriteAllText($Props, $t)
}
function Gradle {
    & (Join-Path $Root "gradlew.bat") --console=plain -p $Root @args
    if ($LASTEXITCODE -ne 0) { Fail "Gradle failed: $args" }
}

# --- checks before anything changes
if (-not (Test-Path (Join-Path $Root "composeApp\sdk\sdk-commit.txt"))) {
    Fail "The Bitwarden SDK isn't built. Run scripts\update-sdk.cmd first."
}
# The server raises the oldest app version it accepts over time. The version the app reports goes up
# with the vault library (scripts\update-sdk.cmd), so an old library means sign-ins may be refused later.
$sdkAge = ((Get-Date) - (Get-Item (Join-Path $Root "composeApp\sdk\sdk-commit.txt")).LastWriteTime).Days
if ($sdkAge -gt 30) {
    Write-Host "== The Bitwarden SDK was built $sdkAge days ago. Bitwarden may soon refuse this version:" -ForegroundColor Yellow
    Write-Host "   run scripts\update-sdk.cmd first (a few minutes), then this again." -ForegroundColor Yellow
    if (-not $Local) {
        $answer = Read-Host "   Publish with the old SDK anyway? (y/N)"
        if ($answer -notmatch '^[yY]') { exit 1 }
    }
}
$Repo = Get-Prop "releasesRepo"
if (-not $Local) {
    if (-not $Repo) { Fail "Set releasesRepo=<owner>/<repo> in gradle.properties." }
    & gh auth status *> $null
    if ($LASTEXITCODE -ne 0) { Fail "The GitHub CLI isn't logged in. Run: gh auth login" }
}

# --- the update signing key: made once. Its public half goes into every build.
# Installing on this computer only needs the public half, so a copy built with install.cmd
# doesn't need the private key, and it still accepts the normal updates.
if ($Local -and (Get-Prop "updatePublicKey")) {
    # Without the private key, keep the published version number. A higher number would skip the
    # next normal update and stop older code from installing.
    if (-not (Test-Path $KeyFile) -and -not $NoBump) {
        $NoBump = $true
        Step "Keeping the published version (only the publisher's copy raises it)"
    }
} elseif (-not (Test-Path $KeyFile)) {
    if (Get-Prop "updatePublicKey") { Fail "updatePublicKey is set but the private key $KeyFile is missing. Restore it from your backup." }
    Step "Creating the update signing key (first run only)"
    $out = & (Join-Path $Root "gradlew.bat") --console=plain -q -p $Root :composeApp:generateUpdateKey
    if ($LASTEXITCODE -ne 0) { $out; Fail "Couldn't create the signing key." }
    $hit = $out | Select-String -Pattern "^updatePublicKey=(.+)$" | Select-Object -First 1
    if (-not $hit) { $out; Fail "Couldn't read the public key from the output above (the private key is at $KeyFile)." }
    $pub = $hit.Matches[0].Groups[1].Value.Trim()
    Set-Prop "updatePublicKey" $pub
    Write-Host ""
    Write-Host "  Signing key saved to $KeyFile" -ForegroundColor Yellow
    Write-Host "  BACK IT UP (USB stick / password manager). If it's lost, installed copies can never update again." -ForegroundColor Yellow
    Write-Host ""
} elseif (-not (Get-Prop "updatePublicKey")) {
    Fail "The signing key exists ($KeyFile) but updatePublicKey in gradle.properties is empty. Put its public key back there."
}

# --- the repo that holds the code and the releases (made private at first)
if (-not $Local) {
    & gh repo view $Repo --json name *> $null
    if ($LASTEXITCODE -ne 0) {
        Step "Creating $Repo (private)"
        & gh repo create $Repo --private --description "SudoVault: persona-based identity compartments on top of Bitwarden"
        if ($LASTEXITCODE -ne 0) { Fail "Couldn't create $Repo." }
    }
    & git -C $Root remote get-url origin *> $null
    if ($LASTEXITCODE -ne 0) { & git -C $Root remote add origin "https://github.com/$Repo.git" }
}

# --- version
if (-not $NoBump) {
    $t = [IO.File]::ReadAllText($Props)
    $t = [regex]::Replace($t, '(?m)^appVersion=(\d+)\.(\d+)\.(\d+)', { param($m) "appVersion=$($m.Groups[1].Value).$($m.Groups[2].Value).$([int]$m.Groups[3].Value + 1)" })
    [IO.File]::WriteAllText($Props, $t)
}
$Version = Get-Prop "appVersion"
$Tag = "v$Version"
Step "SudoVault $Version"
if (-not $Local) {
    & gh release view $Tag --repo $Repo *> $null
    if ($LASTEXITCODE -eq 0) { Fail "$Repo already has release $Tag. Run without -NoBump to make a new version." }
}

# --- build (old installers are deleted first, so only this version is picked up)
Remove-Item (Join-Path $Root "composeApp\build\compose\binaries\main\msi\*.msi") -ErrorAction SilentlyContinue
$tasks = @()
if (-not $NoTest) { $tasks += ":composeApp:desktopTest" }
$tasks += ":composeApp:collectRelease"
Step "Building (tests: $(-not $NoTest))"
Gradle @tasks
$ReleaseDir = Join-Path $Root "composeApp\build\release\$Version"
$Msi = Join-Path $ReleaseDir "SudoVault.msi"
if (-not (Test-Path $Msi)) { Fail "No installer at $Msi" }
$Dist = Join-Path $Root "dist"
New-Item -ItemType Directory -Force $Dist | Out-Null
Copy-Item $Msi $Dist -Force -ErrorAction Stop
Step "Installer: $Dist\SudoVault.msi (version $Version)"

if ($Local) {
    Step "Installing SudoVault $Version (close SudoVault first if it's open)"
    $p = Start-Process msiexec.exe -ArgumentList @("/i", "`"$Dist\SudoVault.msi`"", "/passive") -Wait -PassThru
    if ($p.ExitCode -ne 0 -and $p.ExitCode -ne 3010) { Fail "The installer stopped with code $($p.ExitCode)." }
    Step "Installed SudoVault $Version"
    exit 0
}

# --- the source code for this exact build. The installer includes GPL-3.0 code, so the source
# is published with every release. It holds every project file that git doesn't ignore, as built.
$SourceZip = Join-Path $ReleaseDir "SudoVault-$Version-source.zip"
Remove-Item $SourceZip -ErrorAction SilentlyContinue
$listFile = Join-Path $ReleaseDir "source-files.txt"
& git -C $Root ls-files -co --exclude-standard | Set-Content -Encoding ascii $listFile
if ($LASTEXITCODE -ne 0) { Fail "Couldn't list the source files." }
Push-Location $Root
& "$env:SystemRoot\System32\tar.exe" -a -c -f $SourceZip -T $listFile
$tarExit = $LASTEXITCODE
Pop-Location
Remove-Item $listFile -ErrorAction SilentlyContinue
if ($tarExit -ne 0 -or -not (Test-Path $SourceZip)) { Fail "Couldn't zip the source code." }
$SdkCommit = (Get-Content (Join-Path $Root "composeApp\sdk\sdk-commit.txt") -Raw).Trim()

# --- save the new version number in the code and upload the code, so the release's tag
# points at the exact code it was built from
if (-not $NoBump) {
    & git -C $Root commit -m "Release $Tag" -- gradle.properties | Out-Null
}
& git -C $Root tag -f $Tag | Out-Null
& git -C $Root push --quiet origin HEAD $Tag
if ($LASTEXITCODE -ne 0) { Fail "Couldn't upload the code and tag $Tag to $Repo." }

# --- the signed update list pointing at this release's files, then the release itself
$BaseUrl = "https://github.com/$Repo/releases/download/$Tag"
$manifestArgs = @(":composeApp:releaseManifest", "-PreleaseBaseUrl=$BaseUrl")
if ($Notes) { $manifestArgs += "-PreleaseNotes=$Notes" }
Gradle @manifestArgs

Step "Publishing $Tag on $Repo"
$files = @($Msi, (Join-Path $ReleaseDir "manifest.json"), (Join-Path $ReleaseDir "manifest.json.sig"), $SourceZip)
$relNotes = $(if ($Notes) { $Notes } else { "SudoVault $Version" }) +
    "`n`n**Install on Windows:** download **SudoVault.msi** below and double-click it. No admin rights needed; the app updates itself after that." +
    "`n`nSource code: SudoVault-$Version-source.zip, built with Bitwarden's SDK at https://github.com/bitwarden/sdk-internal/tree/$SdkCommit (GPL-3.0)."
& gh release create $Tag --repo $Repo --verify-tag --title "SudoVault $Version" --notes $relNotes --draft @files
if ($LASTEXITCODE -ne 0) { Fail "Couldn't create the release." }
# Only made public once every file is uploaded, so apps never see a release without its update list.
& gh release edit $Tag --repo $Repo --draft=false --latest
if ($LASTEXITCODE -ne 0) { Fail "The release is uploaded as a draft but couldn't be published. Publish it on GitHub." }

$visibility = (& gh repo view $Repo --json visibility -q .visibility)
Step "Released SudoVault ${Version}: https://github.com/$Repo/releases/tag/$Tag"
if ($visibility -ne "PUBLIC") {
    Write-Host "   $Repo is $visibility, so installed apps can't see this update yet." -ForegroundColor Yellow
    Write-Host "   When you're ready: gh repo edit $Repo --visibility public --accept-visibility-change-consequences" -ForegroundColor Yellow
}
