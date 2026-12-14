param(
    [Parameter(Mandatory = $true)]
    [string]$Version,

    [Parameter(Mandatory = $false)]
    [string]$ApkPath = "",

    [Parameter(Mandatory = $false)]
    [string]$NotesFile = "",

    [Parameter(Mandatory = $false)]
    [string]$Notes = "Galaxy v.$Version release.",

    [Parameter(Mandatory = $false)]
    [string]$Repo = "ikykalok/Galaxy-Website-And-APK"
)

$ErrorActionPreference = "Stop"

if (-not $env:GITHUB_TOKEN) {
    throw "GITHUB_TOKEN environment variable is not set."
}
if (-not $ApkPath) {
    $ApkPath = Join-Path (Join-Path $PSScriptRoot "..\output") "Galaxy v.$Version.apk"
}
if ($NotesFile -and (Test-Path $NotesFile)) {
    $Notes = Get-Content -Path $NotesFile -Raw
}
if (-not (Test-Path $ApkPath)) {
    throw "APK not found at: $ApkPath"
}

$tag = "v.$Version"
$title = "Galaxy v.$Version"
$assetName = "Galaxy v.$Version.apk"

$headers = @{
    Authorization = "Bearer $($env:GITHUB_TOKEN)"
    Accept = "application/vnd.github+json"
    "X-GitHub-Api-Version" = "2022-11-28"
}

$release = $null
try {
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$tag" -Method Get -Headers $headers
    Write-Output "Found existing release '$title' ($tag)."
} catch {
    $body = @{
        tag_name = $tag
        name = $title
        body = $Notes
        draft = $false
        prerelease = $false
    } | ConvertTo-Json -Depth 5
    Write-Output "Creating GitHub Release '$title' ($tag) on $Repo..."
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases" -Method Post -Headers $headers -Body $body -ContentType "application/json"
}

$uploadUrl = $release.upload_url -replace '\{\?name,label\}$', ''
$encodedName = [Uri]::EscapeDataString($assetName)
$fullUploadUrl = "${uploadUrl}?name=${encodedName}&label=${encodedName}"

Write-Output "Uploading APK asset '$assetName' via curl.exe..."
$resp = & curl.exe -sS -X POST `
    -H "Authorization: Bearer $($env:GITHUB_TOKEN)" `
    -H "Accept: application/vnd.github+json" `
    -H "Content-Type: application/vnd.android.package-archive" `
    --data-binary "@$ApkPath" `
    --max-time 3600 `
    $fullUploadUrl

if ($LASTEXITCODE -ne 0) {
    throw "curl.exe upload failed with exit code $LASTEXITCODE"
}

$asset = $resp | ConvertFrom-Json
Write-Output "Release published: $($release.html_url)"
Write-Output "Asset URL: $($asset.browser_download_url)"
