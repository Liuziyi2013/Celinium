#Requires -Version 7.0
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('wear','watch')][string] $Flavor,
    [Parameter(Mandatory)][string] $Serial,
    [Parameter(Mandatory,ParameterSetName='Send')][string] $Send,
    [Parameter(Mandatory,ParameterSetName='Receive')][string] $Receive
)
$ErrorActionPreference = 'Stop'
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe' } else { 'adb.exe' }
$package = 'com.celinium.app.' + $Flavor.ToLowerInvariant()
$folder = "/sdcard/Android/data/$package/files/Transfer"
function Invoke-SelectedDevice {
    $result = & $adb -s $Serial @args
    if ($LASTEXITCODE) { throw 'ADB failed. Check the selected device and its connection.' }
    return $result
}
if (!(Invoke-SelectedDevice shell pm path $package | Where-Object { $_ -like 'package:*' })) {
    throw 'Install the corresponding watch APK on the selected device first.'
}
if ($PSCmdlet.ParameterSetName -eq 'Send') {
    $zip = Get-Item -LiteralPath $Send
    $archive = [IO.Compression.ZipFile]::OpenRead($zip.FullName)
    try { if (!$archive.GetEntry('state.json')) { throw 'Choose a Celinium backup.' } }
    finally { $archive.Dispose() }
    Invoke-SelectedDevice shell mkdir -p $folder
    $staged = "$folder/incoming-$([guid]::NewGuid().ToString('N')).tmp"
    Invoke-SelectedDevice push $zip.FullName $staged
    Invoke-SelectedDevice shell mv $staged "$folder/import.zip"
    Write-Output '已传入备份。在手表的「电脑传输」页点「接收题库」。'
} else {
    $name = Invoke-SelectedDevice shell ls -1 $folder | Where-Object { $_ -match '^Celinium-[0-9]{8}-[0-9]{6}-[0-9]{3}[.]zip$' } | Sort-Object -Descending | Select-Object -First 1
    if (!$name) { throw 'Create a backup on the watch first.' }
    $dest = Join-Path (Resolve-Path -LiteralPath $Receive).Path $name
    if (Test-Path -LiteralPath $dest) { throw 'Backup already exists. Choose another output folder.' }
    Invoke-SelectedDevice pull "$folder/$name" $dest
    Write-Output $dest
}
