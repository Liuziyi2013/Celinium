#Requires -Version 7.0
# Sign the release built by Gradle. Use -CreateKey only for the first local release.
[CmdletBinding()]
param(
    [ValidateSet('phone','wear','watch')][string] $Flavor = 'phone',
    [switch] $CreateKey
)
$Flavor = $Flavor.ToLowerInvariant()
$id = if ($Flavor -eq 'phone') { 'com.celinium.app' } else { "com.celinium.app.$Flavor" }
$platform = @{ phone = 'Android'; wear = 'WearOS'; watch = 'AndroidWatch' }[$Flavor]
$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$signing = Join-Path $repoRoot '.tools/android-signing'
$store = Join-Path $signing 'celinium.p12'
$secret = Join-Path $signing 'password.dpapi'
$release = Join-Path $repoRoot "android/app/build/outputs/apk/$Flavor/release"
$meta = Get-Content -Raw -LiteralPath (Join-Path $release 'output-metadata.json') | ConvertFrom-Json
if ($meta.applicationId -ne $id -or $meta.variantName -ne "${Flavor}Release" -or $meta.elements.Count -ne 1) {
    throw 'Expected one Celinium release APK.'
}
$unsigned = Join-Path $release "app-$Flavor-release-unsigned.apk"
$tools = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$align = Join-Path $tools 'zipalign.exe'
$info = & (Join-Path $tools 'aapt.exe') dump badging $unsigned
if ($LASTEXITCODE -or !($info -match "^package: name='$([regex]::Escape($id))'") -or ($info -match 'application-debuggable')) {
    throw 'Release manifest validation failed.'
}
foreach ($permission in 'android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE') {
    if (!($info -match "^\s*uses-permission: name='$([regex]::Escape($permission))'")) { throw "Missing optional sync permission: $permission" }
}
$watchRequired = [bool]($info -match "^\s*uses-feature: name='android\.hardware\.type\.watch'")
if ($watchRequired -ne ($Flavor -eq 'wear')) { throw 'Watch feature does not match the target.' }
$version = $meta.elements[0].versionName
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Unexpected version.' }
$name = "Celinium_${version}_$platform.apk"
$dest = Join-Path $repoRoot 'dist'
$stage = Join-Path $release 'verified.apk'
if ($CreateKey -and ((Test-Path -LiteralPath $store) -or (Test-Path -LiteralPath $secret))) {
    throw 'Signing identity exists. Omit -CreateKey to keep updates compatible.'
}
if (!$CreateKey -and (!(Test-Path -LiteralPath $store) -or !(Test-Path -LiteralPath $secret))) {
    throw 'Restore the local signing identity before packaging an update.'
}
try {
    if ($CreateKey) {
        New-Item -ItemType Directory -Force -Path $signing | Out-Null
        $random = [System.Security.Cryptography.RandomNumberGenerator]::GetBytes(36)
        $env:CELINIUM_LOCAL_PASS = [Convert]::ToBase64String($random)
        $encrypted = ConvertTo-SecureString -String $env:CELINIUM_LOCAL_PASS -AsPlainText -Force | ConvertFrom-SecureString
        Set-Content -LiteralPath $secret -Value $encrypted -Encoding ascii -NoNewline
        & (Join-Path $env:JAVA_HOME 'bin/keytool.exe') -genkeypair -keystore $store -storetype PKCS12 -alias celinium -keyalg RSA -keysize 3072 -validity 15000 -dname 'CN=Celinium' -storepass:env CELINIUM_LOCAL_PASS -noprompt
        if ($LASTEXITCODE) { throw 'Failed to initialize local signing identity.' }
    } else {
        $protected = Get-Content -LiteralPath $secret -Raw | ConvertTo-SecureString
        $env:CELINIUM_LOCAL_PASS = [System.Net.NetworkCredential]::new('', $protected).Password
    }
    & $signer sign --ks $store --ks-key-alias celinium --ks-pass env:CELINIUM_LOCAL_PASS --v4-signing-enabled false --out $stage $unsigned
    if ($LASTEXITCODE) { throw 'APK signing failed.' }
} finally {
    Remove-Item -LiteralPath Env:CELINIUM_LOCAL_PASS -ErrorAction SilentlyContinue
}
& $signer verify --verbose --print-certs $stage
if ($LASTEXITCODE) { throw 'APK signature verification failed.' }
& $align -c -P 16 4 $stage
if ($LASTEXITCODE) { throw 'APK alignment verification failed.' }
$archive = [IO.Compression.ZipFile]::OpenRead($stage)
try {
    foreach ($abi in 'arm64-v8a','armeabi-v7a','x86','x86_64') {
        $entry = $archive.GetEntry("lib/$abi/libcelinium_sync.so")
        if (!$entry -or $entry.Length -lt 1MB) { throw "Missing or truncated sync library for $abi" }
        $stream = $entry.Open()
        try {
            $magic = 1..4 | ForEach-Object { $stream.ReadByte() }
            if (($magic -join ',') -ne '127,69,76,70') { throw "Invalid ELF for $abi" }
        } finally { $stream.Dispose() }
        $stream = $entry.Open()
        try { $actual = (Get-FileHash -Algorithm SHA256 -InputStream $stream).Hash }
        finally { $stream.Dispose() }
        $library = Join-Path $repoRoot ".tools/sync-prebuild/$abi/libcelinium_sync.so"
        if ($actual -ne (Get-FileHash -LiteralPath $library).Hash) {
            throw "Packaged sync library differs from the current build for $abi"
        }
    }
    $font = @($archive.Entries | Where-Object { $_.FullName.EndsWith('.ttf') })
    if ($font.Count -ne 1) { throw 'Expected exactly one variable font.' }
    $assets = @{
        $font[0].FullName = 'ui/fonts/Chordweave-VF.ttf'
        'assets/ChordWeave-OFL.txt' = 'licenses/ChordWeave-OFL.txt'
        'assets/art.xml' = 'android/app/src/main/assets/art.xml'
        'assets/icons.json' = 'android/app/src/main/assets/icons.json'
    }
    foreach ($item in $assets.GetEnumerator()) {
        $stream = $archive.GetEntry($item.Key).Open()
        try { $actual = (Get-FileHash -Algorithm SHA256 -InputStream $stream).Hash }
        finally { $stream.Dispose() }
        if ($actual -ne (Get-FileHash -LiteralPath (Join-Path $repoRoot $item.Value)).Hash) {
            throw "Packaged asset mismatch: $($item.Key)"
        }
    }
} finally { $archive.Dispose() }
New-Item -ItemType Directory -Path $dest -Force | Out-Null
$apk = Join-Path $dest $name
Copy-Item -LiteralPath $stage -Destination $apk -Force
$hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
Set-Content -LiteralPath "$apk.sha256" -Value "$hash  $name" -Encoding ascii
Write-Output "$hash  $apk"
