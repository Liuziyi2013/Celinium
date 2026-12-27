$ErrorActionPreference = 'Stop'
& node (Join-Path $PSScriptRoot 'native-context.cjs')
if ($LASTEXITCODE -ne 0) { throw 'No isolated test window. Clipboard unchanged.' }
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
$original = [System.Windows.Forms.Clipboard]::GetDataObject()
$fixture = Join-Path $PSScriptRoot '..\test-output\clipboard-new.png'
$image = [System.Drawing.Image]::FromFile((Resolve-Path $fixture).Path)
$exitCode = 1
try {
    [System.Windows.Forms.Clipboard]::SetImage($image)
    & node (Join-Path $PSScriptRoot 'native-paste.cjs')
    $exitCode = $LASTEXITCODE
}
finally {
    $image.Dispose()
    if ($null -ne $original) { [System.Windows.Forms.Clipboard]::SetDataObject($original, $true) }
    else { [System.Windows.Forms.Clipboard]::Clear() }
}
exit $exitCode
