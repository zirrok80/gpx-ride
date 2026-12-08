# Build and run the test app on an Android emulator.
param(
    [string] $Avd,
    [ValidateRange(5554, 5682)][int] $Port = 5558,
    [string] $Gpx
)

$ErrorActionPreference = 'Stop'
if (!$env:ANDROID_HOME) { throw 'Set ANDROID_HOME to the Android SDK.' }
if ($Port % 2 -ne 0) { throw 'Choose an even Android emulator port.' }

$adb = Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe'
$emulator = Join-Path $env:ANDROID_HOME 'emulator/emulator.exe'
$avds = @(& $emulator -list-avds | Where-Object { $_ -ne '' })
if (!$avds.Count) { throw 'Create an Android virtual device in Android Studio Device Manager.' }
if (!$Avd) { $Avd = $avds[0] }
if ($Avd -notin $avds) { throw "Android virtual device '$Avd' was not found." }

$routeFile = $null
if ($Gpx) {
    $routeFile = Get-Item -LiteralPath $Gpx
    if ($routeFile.PSIsContainer -or $routeFile.Extension -ne '.gpx') {
        throw 'Pass a GPX file to -Gpx.'
    }
}

$serial = "emulator-$Port"
$devices = & $adb devices
if (!($devices -match "^$serial\s")) {
    Write-Output "Opening Android emulator $Avd."
    # This is the interactive window used for testing.
    Start-Process -FilePath $emulator -ArgumentList @(
        '-avd', ('"{0}"' -f $Avd), '-port', $Port,
        '-read-only', '-no-snapshot', '-no-boot-anim', '-gpu', 'swiftshader_indirect'
    )
}

& (Join-Path $PSScriptRoot 'build-apk.ps1') -Dummy
$apk = Join-Path $PSScriptRoot 'build/GPX-Ride-dummy.apk'

$deadline = [DateTime]::UtcNow.AddSeconds(120)
do {
    $devices = & $adb devices
    if ($devices -match "^$serial\s+device\s*$") {
        $runningAvd = @(& $adb -s $serial emu avd name | Where-Object { $_ -and $_ -ne 'OK' })
        if ($runningAvd.Count -and $runningAvd[0].Trim() -ne $Avd) {
            throw "$serial is already running a different AVD. Select another port."
        }
        $bootStatus = & $adb -s $serial shell getprop sys.boot_completed
        if ("$bootStatus".Trim() -eq '1') { break }
    }
    if ([DateTime]::UtcNow -ge $deadline) { throw "$serial did not finish starting." }
    Start-Sleep -Seconds 1
} while ($true)

& $adb -s $serial install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'Installation on the emulator failed.' }

if ($routeFile) {
    $folder = '/sdcard/Download/GPX-Ride'
    & $adb -s $serial shell mkdir -p $folder
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the GPX folder on the emulator.' }
    & $adb -s $serial push $routeFile.FullName "$folder/"
    if ($LASTEXITCODE -ne 0) { throw 'Could not copy the GPX file to the emulator.' }
}

# NEW_TASK | CLEAR_TASK starts the new build even if the previous session left the file picker open.
$launch = & $adb -s $serial shell am start -W -f 0x10008000 -n 'de.gpxride.dummy/de.gpxride.MainActivity'
$launch
if ($LASTEXITCODE -ne 0 -or !($launch -match '^Status: ok\s*$')) { throw 'Could not open GPX Ride Dummy.' }
