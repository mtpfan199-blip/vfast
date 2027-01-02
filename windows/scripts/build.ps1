# Builds a portable VFast for Windows into windows\dist.
# Needs Go, git, and an internet connection for the pinned Xray-core source and the two drivers.
# Example:  powershell -ExecutionPolicy Bypass -File windows\scripts\build.ps1 -Version 2.0.0
[CmdletBinding()]
param(
    [string]$Version = '2.0.0',
    [string]$Go = 'go'
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$windows = Split-Path -Parent $PSScriptRoot
$work = Join-Path $windows 'build'
$core = Join-Path $work 'xray-core'
$dist = Join-Path $windows 'dist'
$files = Join-Path $dist 'files'
$licenses = Join-Path $files 'licenses'

Add-Type -AssemblyName System.IO.Compression.FileSystem

function Read-Env([string]$Path) {
    $values = @{}
    foreach ($line in Get-Content $Path -Encoding UTF8) {
        $line = $line.Trim()
        if ($line -eq '' -or $line.StartsWith('#')) { continue }
        $name, $value = $line -split '=', 2
        $values[$name.Trim()] = $value.Trim()
    }
    return $values
}

function Invoke-Checked([string]$What, [scriptblock]$Run) {
    & $Run
    if ($LASTEXITCODE -ne 0) { throw "$What failed with exit code $LASTEXITCODE" }
}

# A packed file from a zip on the web: URL, member, sha256 and where it belongs.
function Get-PackedFile([string]$Url, [string]$Member, [string]$Sha256, [string]$Destination) {
    $archive = [IO.Path]::GetTempFileName()
    try {
        Invoke-WebRequest -UseBasicParsing -Uri $Url -OutFile $archive
        $zip = [IO.Compression.ZipFile]::OpenRead($archive)
        try {
            $entry = $zip.GetEntry($Member)
            if ($null -eq $entry) { throw "$Member is not in $Url" }
            $source = $entry.Open()
            try {
                $target = [IO.File]::Create($Destination)
                try { $source.CopyTo($target) } finally { $target.Dispose() }
            } finally { $source.Dispose() }
        } finally { $zip.Dispose() }
    } finally {
        Remove-Item $archive -Force -ErrorAction SilentlyContinue
    }
    $got = (Get-FileHash $Destination -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($got -ne $Sha256.ToLowerInvariant()) {
        Remove-Item $Destination -Force
        throw "$Destination has sha256 $got, expected $Sha256"
    }
}

$versions = Read-Env (Join-Path $windows 'core\versions.env')
$drivers = Read-Env (Join-Path $windows 'drivers.env')

if (-not (Test-Path (Join-Path $core '.ready'))) {
    if (Test-Path $core) { Remove-Item $core -Recurse -Force }
    New-Item -ItemType Directory $work -Force | Out-Null
    Write-Host "Cloning Xray-core $($versions.XRAY_TAG)..."
    Invoke-Checked 'git clone' {
        git -c advice.detachedHead=false -c core.autocrlf=false clone --quiet --depth 1 `
            --branch $versions.XRAY_TAG https://github.com/XTLS/Xray-core $core
    }
    $have = (& git -C $core rev-parse HEAD).Trim()
    if ($have -ne $versions.XRAY_COMMIT) {
        throw "Xray-core $($versions.XRAY_TAG) is $have, expected $($versions.XRAY_COMMIT)"
    }
    foreach ($patch in Get-ChildItem (Join-Path $windows 'core\patches\*.patch') | Sort-Object Name) {
        Write-Host "Applying $($patch.Name)"
        Invoke-Checked "patch $($patch.Name)" {
            git -C $core -c core.autocrlf=false apply --whitespace=nowarn $patch.FullName
        }
    }
    New-Item -ItemType File (Join-Path $core '.ready') | Out-Null
}

$windivert = Join-Path $work 'WinDivert64.sys'
$wintun = Join-Path $work 'wintun.dll'
if (-not (Test-Path $windivert)) {
    Write-Host 'Fetching WinDivert...'
    Get-PackedFile $drivers.WINDIVERT_URL $drivers.WINDIVERT_FILE $drivers.WINDIVERT_SHA256 $windivert
}
if (-not (Test-Path $wintun)) {
    Write-Host 'Fetching Wintun...'
    Get-PackedFile $drivers.WINTUN_URL $drivers.WINTUN_FILE $drivers.WINTUN_SHA256 $wintun
}
foreach ($assets in 'decoy\windivert\assets', 'tls\tlsspoof\windivert\assets', 'finalmask\rawpacket\windivert\assets') {
    Copy-Item $windivert (Join-Path $core "transport\internet\$assets\WinDivert64.sys") -Force
}

# go-winres writes the .syso into the working directory, so the build runs in windows\.
$res = Join-Path $work 'winres'
New-Item -ItemType Directory (Join-Path $res 'ui') -Force | Out-Null
Copy-Item (Join-Path $windows 'ui\icon.ico') (Join-Path $res 'ui\icon.ico') -Force
$manifest = (Get-Content (Join-Path $windows 'winres.json') -Raw -Encoding UTF8).Replace('@VERSION@', $Version)
[IO.File]::WriteAllText((Join-Path $res 'winres.json'), $manifest, (New-Object Text.UTF8Encoding($false)))

if (Test-Path $dist) { Remove-Item $dist -Recurse -Force }
New-Item -ItemType Directory $licenses -Force | Out-Null

Push-Location $windows
try {
    Write-Host 'Building resources...'
    Invoke-Checked 'go-winres' {
        & $Go run github.com/tc-hib/go-winres@v0.3.3 make --in (Join-Path $res 'winres.json') --arch amd64
    }

    Write-Host 'Building VFast.exe...'
    $env:CGO_ENABLED = '0'
    $env:GOOS = 'windows'
    $env:GOARCH = 'amd64'
    $ldflags = "-s -w -H=windowsgui -checklinkname=0 -X main.version=$Version"
    Invoke-Checked 'go build' {
        & $Go build -trimpath -buildvcs=false '-ldflags' $ldflags -o (Join-Path $files 'VFast.exe') .
    }
} finally {
    Pop-Location
    Remove-Item (Join-Path $windows 'rsrc_windows_amd64.syso') -Force -ErrorAction SilentlyContinue
}

Copy-Item $wintun (Join-Path $files 'wintun.dll')
Copy-Item (Join-Path $windows 'PORTABLE-README.txt') (Join-Path $files 'README.txt')
Copy-Item (Join-Path $windows 'LICENSE') (Join-Path $licenses 'Neko-v2ray-MPL-2.0.txt')
Copy-Item (Join-Path $windows 'licenses\*') $licenses
Copy-Item (Join-Path $windows '..\LICENSE') (Join-Path $licenses 'VFast-GPL-3.0.txt')
Copy-Item (Join-Path $windows '..\licenses\VT323-OFL.txt') $licenses
Copy-Item (Join-Path $windows '..\licenses\pixelarticons-MIT.txt') $licenses
Copy-Item (Join-Path $core 'LICENSE') (Join-Path $licenses 'Xray-core-MPL-2.0.txt')
Copy-Item (Join-Path $core 'transport\internet\decoy\windivert\assets\LICENSE.txt') (Join-Path $licenses 'WinDivert.txt')

$zip = Join-Path $dist "VFast-$Version-windows-x64.zip"
[IO.Compression.ZipFile]::CreateFromDirectory($files, $zip, [IO.Compression.CompressionLevel]::Optimal, $false)
$hash = (Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant()
"$hash *VFast-$Version-windows-x64.zip" | Set-Content (Join-Path $dist 'SHA256SUMS.txt') -Encoding ASCII
Write-Host "Built $zip"
Get-Content (Join-Path $dist 'SHA256SUMS.txt')
