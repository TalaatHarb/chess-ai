param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$')]
    [string] $Version
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if (-not $IsWindows) { throw 'Windows app images must be built on Windows.' }

$root = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$target = Join-Path $root 'chess-ai\target'
$jarName = "chess-ai-$Version-all.jar"
$jar = Join-Path $target $jarName
if (-not (Test-Path $jar -PathType Leaf)) { throw "Build the release JAR first: $jar" }
$inputDirectory = Join-Path $target 'portable-input'
$destination = Join-Path $target 'portable'
$checkDirectory = Join-Path $target 'portable-check'
foreach ($path in @($inputDirectory, $destination, $checkDirectory)) {
    if (Test-Path $path) { throw "Packaging directory already exists; run Maven clean first: $path" }
}
New-Item -ItemType Directory -Path $inputDirectory | Out-Null
Copy-Item $jar $inputDirectory
$appVersion = ($Version -split '-', 2)[0]
& jpackage --type app-image --name ChessAiExplorer --app-version $appVersion `
    --vendor TalaatHarb --description 'Chess AI Explorer' `
    --input $inputDirectory --main-jar $jarName `
    --main-class net.talaatharb.chess.ChessAiLauncher `
    --java-options '--enable-native-access=ALL-UNNAMED' --dest $destination
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed.' }

$image = Join-Path $destination 'ChessAiExplorer'
Copy-Item (Join-Path $root 'LICENSE') (Join-Path $image 'LICENSE.txt')
Copy-Item (Join-Path $root 'README.md') $image
$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Path $dist -Force | Out-Null
$archive = Join-Path $dist "chess-ai-$Version-Windows-x64-portable.zip"
Compress-Archive -Path $image -DestinationPath $archive
Expand-Archive -Path $archive -DestinationPath $checkDirectory
$extractedImage = Join-Path $checkDirectory 'ChessAiExplorer'
if (-not (Test-Path (Join-Path $extractedImage 'runtime\bin\server\jvm.dll'))) {
    throw 'Portable ZIP is missing the bundled runtime.'
}

$savedPath = $env:PATH
$savedJavaHome = $env:JAVA_HOME
$process = $null
$children = @()
try {
    $env:JAVA_HOME = $null
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
    $process = Start-Process -FilePath (Join-Path $extractedImage 'ChessAiExplorer.exe') `
        -WorkingDirectory $extractedImage -PassThru
    $deadline = [DateTime]::UtcNow.AddSeconds(60)
    do {
        Start-Sleep -Milliseconds 250
        $process.Refresh()
        if ($process.HasExited) { throw "Portable application exited with code $($process.ExitCode)." }
        # The Windows jpackage launcher can delegate the GUI to a child process.
        $children = @(Get-CimInstance Win32_Process -Filter "ParentProcessId = $($process.Id)" |
            ForEach-Object { Get-Process -Id $_.ProcessId })
        $ready = $false
        foreach ($candidate in @($process) + $children) {
            $candidate.Refresh()
            if (-not $candidate.HasExited -and $candidate.MainWindowHandle -ne [IntPtr]::Zero `
                    -and $candidate.MainWindowTitle -eq 'Chess AI Explorer') {
                $ready = $true
                break
            }
        }
    } until ($ready -or [DateTime]::UtcNow -ge $deadline)
    if (-not $ready) { throw 'Portable application did not show its window within 60 seconds.' }
    Write-Host "Verified portable application without installed Java: $archive"
} finally {
    $env:PATH = $savedPath
    $env:JAVA_HOME = $savedJavaHome
    foreach ($child in $children) {
        if (-not $child.HasExited) { Stop-Process -Id $child.Id }
    }
    if ($null -ne $process -and -not $process.HasExited) {
        Stop-Process -Id $process.Id
    }
}
