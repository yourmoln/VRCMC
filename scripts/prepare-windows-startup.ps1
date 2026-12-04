#Requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$AppImage,

    [Parameter(Mandatory = $true)]
    [string]$JavaHome
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$image = (Get-Item -LiteralPath $AppImage).FullName
$launcher = Join-Path $image 'VRCMC.exe'
$configPath = Join-Path $image 'app\VRCMC.cfg'
$archiveOption = 'java-options=-XX:SharedArchiveFile=$APPDIR\startup.jsa'
$config = [IO.File]::ReadAllText($configPath)
$config = $config -replace ('(?m)^' + [regex]::Escape($archiveOption) + '\r?\n'), ''
$mainClass = [regex]::Match($config, '(?m)^app\.mainclass=([^\r\n]+)')
if (!$config.Contains('[JavaOptions]') -or !$mainClass.Success) {
    throw "Unexpected launcher configuration in $configPath"
}
$entryPoint = $mainClass.Groups[1].Value

# Inno Setup can round file timestamps to two-second precision. HotSpot
# requires the installed JAR timestamps to match those in the archive.
$installerTimestampTicks = 2 * [TimeSpan]::TicksPerSecond
foreach ($jar in Get-ChildItem -LiteralPath (Join-Path $image 'app') -File -Filter '*.jar') {
    $time = $jar.LastWriteTimeUtc
    $jar.LastWriteTimeUtc = $time.AddTicks(-($time.Ticks % $installerTimestampTicks))
}

$tempRoot = (Get-Item -LiteralPath ([IO.Path]::GetTempPath())).FullName
$profileName = "vrcmc-cds-$([guid]::NewGuid())"
$trainingDir = New-Item -ItemType Directory -Path (Join-Path $tempRoot $profileName)
$profileLauncher = Join-Path $image "$profileName.exe"
$profileConfigPath = Join-Path $image "app\$profileName.cfg"
$profileJar = Join-Path $image "app\$profileName.jar"

function Invoke-AppImage([string]$Executable, [string]$VmOptions) {
    $startInfo = New-Object Diagnostics.ProcessStartInfo
    $startInfo.FileName = $Executable
    $startInfo.WorkingDirectory = $trainingDir.FullName
    $startInfo.UseShellExecute = $false
    $startInfo.EnvironmentVariables['APPDATA'] = $trainingDir.FullName
    $startInfo.EnvironmentVariables['LOCALAPPDATA'] = $trainingDir.FullName
    $startInfo.EnvironmentVariables['JAVA_TOOL_OPTIONS'] = $VmOptions
    $startInfo.EnvironmentVariables.Remove('_JAVA_OPTIONS')
    $startInfo.EnvironmentVariables.Remove('JDK_JAVA_OPTIONS')

    $process = [Diagnostics.Process]::Start($startInfo)
    try {
        if (!$process.WaitForExit(120000)) {
            $null = & taskkill.exe /PID $process.Id /T /F
            throw "VRCMC startup archive step timed out: $VmOptions"
        }
        if ($process.ExitCode -ne 0) {
            throw "VRCMC startup archive step exited with code $($process.ExitCode): $VmOptions"
        }
    } finally {
        $process.Dispose()
    }
}

try {
    $classes = New-Item -ItemType Directory -Path (Join-Path $trainingDir.FullName 'classes')
    $preferences = New-Item -ItemType Directory -Path (Join-Path $trainingDir.FullName 'VRCMC')
    [IO.File]::WriteAllText(
        (Join-Path $preferences.FullName 'translation-settings.json'),
        '{"disableAutomaticUpdateCheck":true}'
    )

    & (Join-Path $JavaHome 'bin\javac.exe') --release 21 -d $classes.FullName (Join-Path $PSScriptRoot 'StartupArchiveProfile.java')
    if ($LASTEXITCODE -ne 0) { throw 'Could not compile the startup profiling launcher' }
    & (Join-Path $JavaHome 'bin\jar.exe') --create --file $profileJar -C $classes.FullName .
    if ($LASTEXITCODE -ne 0) { throw 'Could not package the startup profiling launcher' }

    $profileConfig = $config.Replace($mainClass.Value, 'app.mainclass=StartupArchiveProfile')
    $profileConfig = $profileConfig.Replace(
        '[JavaOptions]',
        ('app.classpath=$APPDIR\' + "$profileName.jar`r`n[JavaOptions]")
    )
    [IO.File]::WriteAllText($profileConfigPath, $profileConfig)
    Copy-Item -LiteralPath $launcher -Destination $profileLauncher
    (Get-Item -LiteralPath $profileLauncher).IsReadOnly = $false

    Invoke-AppImage $profileLauncher "-Xshare:off -XX:DumpLoadedClassList=loaded-classes.txt -Dvrcmc.startup.main=$entryPoint"
    $classList = Join-Path $trainingDir.FullName 'loaded-classes.txt'
    $windowOpened = Join-Path $trainingDir.FullName 'window-opened'
    if (!(Test-Path -LiteralPath $windowOpened) -or !(Test-Path -LiteralPath $classList)) {
        throw 'The profiling run did not reach the main window'
    }

    # The static archive must describe the distributed classpath, without the
    # profiling launcher. Dump it using the same JVM and classpath as the release.
    $classNames = [IO.File]::ReadAllLines($classList) |
        Where-Object { $_ -cnotmatch 'StartupArchiveProfile' }
    [IO.File]::WriteAllLines($classList, [string[]]$classNames)
    [IO.File]::WriteAllText($profileConfigPath, $config)
    Invoke-AppImage $profileLauncher '-Xshare:dump -XX:SharedClassListFile=loaded-classes.txt -XX:SharedArchiveFile=startup.jsa'

    # Require archive loading during the build. The shipped launcher keeps
    # HotSpot's default fallback when a shared archive cannot be used.
    Remove-Item -LiteralPath $windowOpened
    [IO.File]::WriteAllText($profileConfigPath, $profileConfig)
    Invoke-AppImage $profileLauncher "-Xshare:on -XX:SharedArchiveFile=startup.jsa -Xlog:class+load=info:verify.log -Dvrcmc.startup.main=$entryPoint"
    $sharedMainClass = "$entryPoint source: shared objects file"
    if (!(Test-Path -LiteralPath $windowOpened) -or
        !(Select-String -LiteralPath (Join-Path $trainingDir.FullName 'verify.log') -SimpleMatch $sharedMainClass -Quiet)) {
        throw 'The startup archive did not load the application entry point'
    }

    $archive = Join-Path $trainingDir.FullName 'startup.jsa'
    Copy-Item -LiteralPath $archive -Destination (Join-Path $image 'app\startup.jsa')
    [IO.File]::WriteAllText($configPath, $config.Replace('[JavaOptions]', "[JavaOptions]`r`n$archiveOption"))
    Write-Host ('Windows startup archive: {0:N1} MiB' -f ((Get-Item -LiteralPath $archive).Length / 1MB))
} finally {
    foreach ($file in @($profileLauncher, $profileConfigPath, $profileJar)) {
        if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file }
    }
    $resolvedTrainingDir = Get-Item -LiteralPath $trainingDir.FullName
    if ($resolvedTrainingDir.Parent.FullName -eq $tempRoot -and
        $resolvedTrainingDir.Name -like 'vrcmc-cds-*' -and
        !($resolvedTrainingDir.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        Remove-Item -LiteralPath $resolvedTrainingDir.FullName -Recurse
    }
}
