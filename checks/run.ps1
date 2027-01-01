$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$out = Join-Path (Get-Location) 'build/checks'
[IO.Directory]::CreateDirectory($out) | Out-Null
$package = 'app/src/main/java/de/gpxride'
$sources = @("$package/Coastline.java", "$package/LandscapeProfile.java", "$package/SegmentRanking.java", "$package/Segments.java", "$package/Route.java", "$package/RouteWind.java", "$package/RidePhysics.java", "$package/RideRecording.java", "$package/PeakPower.java", "$package/PowerDistribution.java", "$package/HeartRateDistribution.java", "$package/BikeProtocol.java", "$package/HeartRateZones.java", "$package/PowerZones.java", "$package/LivePowerAverage.java", './checks/RideChecks.java')
$sources += "$package/Workout.java"
$sources += "$package/AppRelease.java"
$sources += "$package/TileCodec.java"
& (Join-Path $env:JAVA_HOME 'bin/javac.exe') -encoding UTF-8 -d $out @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& (Join-Path $env:JAVA_HOME 'bin/java.exe') -cp $out de.gpxride.RideChecks
exit $LASTEXITCODE
