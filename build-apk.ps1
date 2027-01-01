# Build with the installed Android SDK and JDK 17. Gradle is optional.
param([switch] $TrainerOnly, [switch] $Dummy, [string] $OutputPath)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

if ($TrainerOnly -and $Dummy) { throw 'Choose either -TrainerOnly or -Dummy.' }

function Invoke-Tool {
    param([string] $Program, [string[]] $ToolArgs)
    & $Program @ToolArgs
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}

function Get-FilamentLibraries {
    param([string] $Cache, [string] $Work)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $version = '1.75.0'
    $libraries = [ordered]@{
        'filament-android' = 'CFDA4DC400147DAF9D7433AEE71034B644BF01E928A5BC2FE8F84F53E569D73E'
        'gltfio-android' = '1DB729E7E3B372EB00F09CF20A03E6A6EA539A74F640FAEB15E3ECAEEBA25DC3'
    }
    foreach ($name in $libraries.Keys) {
        $file = "$name-$version.aar"
        $archive = Join-Path $Cache $file
        if (!(Test-Path -LiteralPath $archive) -or (Get-FileHash -LiteralPath $archive).Hash -ne $libraries[$name]) {
            $download = Join-Path $Work $file
            Invoke-WebRequest -UseBasicParsing -Uri "https://repo.maven.apache.org/maven2/com/google/android/filament/$name/$version/$file" -OutFile $download
            if ((Get-FileHash -LiteralPath $download).Hash -ne $libraries[$name]) {
                throw "Unexpected checksum for $file"
            }
            Copy-Item -LiteralPath $download -Destination $archive -Force
        }
        $folder = Join-Path $Work $name
        [IO.Compression.ZipFile]::ExtractToDirectory($archive, $folder)
        foreach ($abi in Get-ChildItem (Join-Path $folder 'jni') -Directory) {
            $target = Join-Path $Work "lib/$($abi.Name)"
            [IO.Directory]::CreateDirectory($target) | Out-Null
            Copy-Item (Join-Path $abi.FullName '*.so') -Destination $target
        }
        Join-Path $folder 'classes.jar'
    }
}

if (!$env:ANDROID_HOME -or !$env:JAVA_HOME) {
    throw 'Set ANDROID_HOME and JAVA_HOME to the Android SDK and JDK 17.'
}
$sdkTools = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
$androidJar = Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
$source = Join-Path $PSScriptRoot 'app/src/main'
$buildDir = Join-Path $PSScriptRoot 'build'
$work = Join-Path $buildDir ([Guid]::NewGuid().ToString('N'))
$classes = Join-Path $work 'classes'
$dex = Join-Path $work 'dex'
[IO.Directory]::CreateDirectory($classes) | Out-Null
[IO.Directory]::CreateDirectory($dex) | Out-Null

try {
    $java = Join-Path $env:JAVA_HOME 'bin/javac.exe'
    $jar = Join-Path $env:JAVA_HOME 'bin/jar.exe'
    $keytool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
    $aapt = Join-Path $sdkTools 'aapt2.exe'
    $resources = Join-Path $work 'resources.zip'
    $unaligned = Join-Path $work 'unaligned.apk'
    $aligned = Join-Path $work 'aligned.apk'
    $signed = Join-Path $work 'signed.apk'
    $manifestPath = Join-Path $work 'AndroidManifest.xml'
    $keystore = Join-Path $buildDir 'debug.keystore'
    $applicationId = if ($Dummy) { 'de.gpxride.dummy' } else { 'de.gpxride' }
    $appLabel = if ($Dummy) { 'GPX Ride Dummy' } else { 'GPX Ride' }
    $outputName = if ($TrainerOnly) { 'GPX-Ride.apk' }
        elseif ($Dummy) { 'GPX-Ride-dummy.apk' }
        else { 'GPX-Ride-debug.apk' }
    $output = if ($OutputPath) { $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputPath) }
        else { Join-Path $buildDir $outputName }

    $sources = Get-ChildItem (Join-Path $source 'java') -Recurse -Filter '*.java' | ForEach-Object FullName
    $libraries = @(Get-FilamentLibraries $buildDir $work)
    $classpath = (@($androidJar) + $libraries) -join [IO.Path]::PathSeparator
    Invoke-Tool $java (@('-encoding', 'UTF-8', '-source', '17', '-target', '17', '-classpath', $classpath, '-d', $classes) + $sources)
    $classesJar = Join-Path $work 'classes.jar'
    Invoke-Tool $jar @('--create', '--file', $classesJar, '-C', $classes, '.')
    Invoke-Tool (Join-Path $sdkTools 'd8.bat') (@('--min-api', '31', '--lib', $androidJar, '--output', $dex, $classesJar) + $libraries)
    Invoke-Tool $aapt @('compile', '--dir', (Join-Path $source 'res'), '-o', $resources)
    $manifest = [xml](Get-Content -Raw -LiteralPath (Join-Path $source 'AndroidManifest.xml'))
    $manifest.DocumentElement.SetAttribute('package', $applicationId)
    [void] $manifest.manifest.application.SetAttribute('label', 'http://schemas.android.com/apk/res/android', $appLabel)
    $manifest.Save($manifestPath)
    $linkOptions = @('link', '--manifest', $manifestPath, '-I', $androidJar,
        '--version-code', '16', '--version-name', '0.1.15', '-o', $unaligned)
    if (!$TrainerOnly) { $linkOptions += @('-A', (Join-Path $PSScriptRoot 'app/src/demo/assets')) }
    Invoke-Tool $aapt ($linkOptions + $resources)
    Invoke-Tool $jar @('--update', '--file', $unaligned, '-C', $dex, 'classes.dex')
    Invoke-Tool $jar @('--update', '--file', $unaligned, '-C', $source, 'assets')
    Invoke-Tool $jar @('--update', '--no-compress', '--file', $unaligned, '-C', $source, 'assets/workout-silbersee/model.glb',
        '-C', $source, 'assets/workout-costa-serena/model.glb')
    Invoke-Tool $jar @('--update', '--no-compress', '--file', $unaligned, '-C', $work, 'lib')
    if ($Dummy) {
        Invoke-Tool $jar @('--update', '--no-compress', '--file', $unaligned,
            '-C', (Join-Path $PSScriptRoot 'app/src/dummy'), 'assets')
    }
    Invoke-Tool (Join-Path $sdkTools 'zipalign.exe') @('-P', '16', '-f', '4', $unaligned, $aligned)

    if (!(Test-Path -LiteralPath $keystore)) {
        Invoke-Tool $keytool @('-genkeypair', '-keystore', $keystore, '-alias', 'androiddebugkey',
            '-storepass', 'android', '-keypass', 'android', '-keyalg', 'RSA', '-keysize', '2048',
            '-validity', '10000', '-dname', 'CN=Android Debug,O=Android,C=US')
    }
    Invoke-Tool (Join-Path $sdkTools 'apksigner.bat') @('sign', '--ks', $keystore,
        '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', $signed, $aligned)
    Invoke-Tool (Join-Path $sdkTools 'apksigner.bat') @('verify', $signed)
    [IO.Directory]::CreateDirectory((Split-Path -Parent $output)) | Out-Null
    Copy-Item -LiteralPath $signed -Destination $output -Force
    Write-Output $output
} finally {
    $resolvedWork = (Resolve-Path -LiteralPath $work).Path
    $resolvedBuild = (Resolve-Path -LiteralPath $buildDir).Path
    if ((Split-Path -Parent $resolvedWork) -eq $resolvedBuild) {
        Remove-Item -LiteralPath $resolvedWork -Recurse -Force
    }
}
