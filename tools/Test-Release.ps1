#requires -Version 7.0
# Run the finished JAR through the locally installed Forge, outside every PCL instance.
# Supply the path to .minecraft and a locally installed Forge 47.4.32 profile.
[CmdletBinding()]
param(
    [switch]$WithPack, [switch]$Movie, [switch]$Survival, [switch]$Audit,
    [string]$Minecraft = (Join-Path $env:APPDATA '.minecraft'),
    [Parameter(Mandatory)][ValidateNotNullOrEmpty()][string]$ProfileName
)
if ($Audit -and ($Survival -or $Movie)) { throw 'Use the audit as a separate run' }
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$Minecraft = (Resolve-Path -LiteralPath $Minecraft).Path
$profileDir = Join-Path $Minecraft 'versions' $ProfileName
$json = Get-Content -Raw -Encoding utf8 -LiteralPath "$profileDir\$ProfileName.json" | ConvertFrom-Json
if ($json.mainClass -ne 'cpw.mods.bootstraplauncher.BootstrapLauncher' -or
    $json.arguments.game -notcontains '47.4.32' -or $json.arguments.game -notcontains '1.20.1') {
    throw 'Unexpected local Forge profile'
}
$libraries = Join-Path $Minecraft 'libraries'
$cp = foreach ($lib in $json.libraries) {
    if ($lib.name -like 'ca.weblite:java-objc-bridge:*') { continue }
    if ($lib.name -match ':linux-') { continue }
    if ($lib.name -match ':natives-' -and $lib.name -notmatch ':natives-windows$') { continue }
    $path = Join-Path $libraries $lib.downloads.artifact.path
    (Get-Item -LiteralPath $path).FullName
}
$java = (Get-Command java.exe -CommandType Application | Select-Object -First 1).Source
if (!(Select-String -LiteralPath (Join-Path (Split-Path (Split-Path $java)) 'release') -Pattern '^JAVA_VERSION="17\.')) {
    throw 'Run this script with Java 17 on PATH'
}
$batch = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0,8)
$game = Join-Path $root "run-release\$batch\run-capture"
$mods = Join-Path $game 'mods'
$natives = Join-Path $game 'natives'
New-Item -ItemType Directory -Path $game | Out-Null
New-Item -ItemType Directory -Path $mods,$natives | Out-Null
Write-Host "QA directory  $game"
Copy-Item -LiteralPath "$root\build\libs\Galeveil-Forge-1.20.1-1.1.0.jar","$root\build\qa\GaleveilProbe.jar" -Destination $mods
if ($WithPack) {
    $pack = @(Get-ChildItem -LiteralPath "$profileDir\mods" -File -Filter '*.jar' | Where-Object {
        $_.Name -in @('[是，史蒂夫模型] ysm-2.6.5-forge+mc1.20.1-release.jar','geckolib-forge-1.20.1-4.8.6.jar','genshinslime-1.0.0.jar')
    })
    if ($pack.Count -ne 3) { throw 'Expected the known YSM, GeckoLib and GenshinSlime JARs' }
    Copy-Item -LiteralPath $pack.FullName -Destination $mods
    # Hide only the extra YSM HUD model in this throwaway recording profile.
    New-Item -ItemType Directory -Path "$game\config" | Out-Null
    "[extra_player_render]`nDisablePlayerRender = true`n[loading_state_screen]`nDisableLoadingStateScreen = true" |
        Set-Content -LiteralPath "$game\config\yes_steve_model-client.toml" -Encoding ascii
}
Get-ChildItem -LiteralPath "$profileDir\$ProfileName-natives" -File -Filter '*.dll' | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination $natives
}
$cp += "$profileDir\$ProfileName.jar"
@'
version:3465
soundCategory_music:0.0
soundCategory_master:0.0
showSubtitles:false
pauseOnLostFocus:false
onboardAccessibility:false
enableVsync:false
maxFps:90
'@ | Set-Content -LiteralPath "$game\options.txt" -Encoding ascii
$launch = @('-Xms512M','-Xmx3G','-Dfile.encoding=UTF-8','-Dforge.disableVersionCheck=true')
if ($Movie) { $launch += '-Dgaleveil.movie=true' }
if ($Survival) { $launch += '-Dgaleveil.survival=true' }
if ($Audit) {
    $launch += '-Dgaleveil.audit=true'
    # The sound engine skips active channels if completely muted. Keep the test
    # instance at -80 dB, independent of system audio and the real PCL profile.
    (Get-Content -Raw -LiteralPath "$game\options.txt").Replace('soundCategory_master:0.0','soundCategory_master:0.0001') |
        Set-Content -LiteralPath "$game\options.txt" -Encoding ascii
}
foreach ($item in $json.arguments.jvm) {
    if ($item -isnot [string]) { continue }
    $arg = $item.Replace('${library_directory}', $libraries).Replace('${classpath_separator}', ';')
    $arg = $arg.Replace('${natives_directory}', $natives).Replace('${classpath}', ($cp -join ';'))
    $arg = $arg.Replace('${launcher_name}', 'GaleveilQA').Replace('${launcher_version}', '1')
    $launch += $arg.Replace('${version_name}', $ProfileName)
}
$launch += @('cpw.mods.bootstraplauncher.BootstrapLauncher','--username','GaleveilQA',
    '--version',$ProfileName,'--gameDir',$game,'--assetsDir',"$Minecraft\assets",'--assetIndex','5',
    '--uuid','760f7fbe11f43a829ea3417d94ffba32','--accessToken','0','--userType','legacy',
    '--versionType','release','--width','1600','--height','900','--launchTarget','forgeclient',
    '--fml.forgeVersion','47.4.32','--fml.mcVersion','1.20.1','--fml.forgeGroup','net.minecraftforge',
    '--fml.mcpVersion','20230612.114412')
$start = [Diagnostics.ProcessStartInfo]::new($java)
$start.UseShellExecute = $false
$start.CreateNoWindow = $true
$start.WindowStyle = [Diagnostics.ProcessWindowStyle]::Hidden
$start.WorkingDirectory = $game
$start.RedirectStandardOutput = $true
$start.RedirectStandardError = $true
foreach ($arg in $launch) { $start.ArgumentList.Add($arg) }
$process = [Diagnostics.Process]::Start($start)
$stdout = [IO.File]::Create("$game\stdout.log")
$stderr = [IO.File]::Create("$game\stderr.log")
try {
    $outTask = $process.StandardOutput.BaseStream.CopyToAsync($stdout)
    $errTask = $process.StandardError.BaseStream.CopyToAsync($stderr)
    if (!$process.WaitForExit(330000)) {
        # Only the one isolated child created by this invocation.
        $process.Kill()
        $process.WaitForExit()
        throw "QA timeout in $game"
    }
    [Threading.Tasks.Task]::WaitAll([Threading.Tasks.Task[]]@($outTask,$errTask))
    $exit = $process.ExitCode
} finally {
    $stdout.Dispose()
    $stderr.Dispose()
    $process.Dispose()
}
Select-String -LiteralPath "$game\stdout.log" -SimpleMatch '[GaleveilQA]' | ForEach-Object { $_.Line }
if ($exit -ne 0) {
    Get-Content -LiteralPath "$game\stderr.log","$game\stdout.log" -Tail 22
    throw "Forge returned $exit in $game"
}
$shots = Get-ChildItem -LiteralPath "$game\screenshots" -File -Filter 'galeveil-*.png'
if ($Audit) {
    if ($shots.Count -lt 4 -or !(Select-String -LiteralPath "$game\stdout.log" -SimpleMatch 'AUDIT PASS' -Quiet)) { throw 'Audio and lighting audit failed' }
} elseif ($Survival) {
    if ($shots.Count -lt 3 -or !(Select-String -LiteralPath "$game\stdout.log" -SimpleMatch 'SURVIVAL PASS' -Quiet)) { throw 'Survival probe failed' }
} elseif ($shots.Count -lt 20) { throw "Only $($shots.Count) screenshots produced" }
if ($Movie -and !(Test-Path -LiteralPath "$game\screenshots\galeveil-preview.mp4" -PathType Leaf)) {
    throw 'Preview MP4 is missing'
}
Write-Output "Completed $($shots.Count) captures in $game\screenshots"
