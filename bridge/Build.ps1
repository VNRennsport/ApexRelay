# Build on Windows x64 with Go 1.23+ and NSIS 3.11+ (amd64-unicode).
# The checked-in .syso holds the icon, version and DPI manifest.
param([string]$MakeNSIS = "makensis.exe")
$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
try {
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    $env:CGO_ENABLED = "0"
    $dist = Join-Path $PSScriptRoot "build"
    New-Item -ItemType Directory -Force -Path $dist | Out-Null
    go test ./...
    if ($LASTEXITCODE -ne 0) { throw "Tests failed" }
    go build -trimpath -ldflags "-H=windowsgui -s -w" -o "$dist\ApexBridge.exe" .
    if ($LASTEXITCODE -ne 0) { throw "Build failed" }
    $files = @("packaging\notices.txt") + @(Get-ChildItem "..\*.txt" | Sort-Object Name | Select-Object -ExpandProperty FullName)
    Get-Content -Encoding UTF8 -Path $files | Set-Content -Encoding UTF8 -Path "$dist\Notices.txt"
    Compress-Archive -Path "$dist\ApexBridge.exe","$dist\Notices.txt" -DestinationPath "$dist\ApexRelay-Portable.zip" -Force
    & $MakeNSIS "/DDIST=$dist" "packaging\setup.nsi"
    if ($LASTEXITCODE -ne 0) { throw "Installer generation failed" }
} finally {
    Pop-Location
}
