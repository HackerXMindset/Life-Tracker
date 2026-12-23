# Runs the real installer on a real Windows machine (CI) the way it will be used, and fails loudly when something is off.
#   test-install.ps1 -Setup out\Kairos-Windows-Setup.exe [-OldMsi old\Kairos-Windows-Setup.msi]
param([Parameter(Mandatory)][string]$Setup, [string]$OldMsi = "")
$ErrorActionPreference = "Stop"

$Setup = (Resolve-Path $Setup).Path
$dir = Join-Path $env:LOCALAPPDATA "Programs\Kairos"
$exe = Join-Path $dir "Kairos.exe"
$oldExe = Join-Path $env:LOCALAPPDATA "Kairos\Kairos.exe"
$data = Join-Path $env:APPDATA "Kairos"
$logs = New-Item -ItemType Directory -Force install-logs

function Check($ok, $what) { if (-not $ok) { throw "FAILED: $what" }; Write-Host "ok: $what" }
function Kairos { @(Get-Process Kairos -ErrorAction SilentlyContinue) }
function WaitFor($seconds, [scriptblock]$test) {
  $end = (Get-Date).AddSeconds($seconds)
  while ((Get-Date) -lt $end) { if (& $test) { return $true }; Start-Sleep -Milliseconds 500 }
  return $false
}
function StopKairos { Kairos | Stop-Process -Force -ErrorAction SilentlyContinue; Start-Sleep 3 }
# Not Start-Process -Wait: that would also wait for the Kairos the installer starts again.
function RunSetup($log) {
  $p = Start-Process $Setup -ArgumentList "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART", "/LOG=`"$logs\$log`"" -PassThru
  $null = $p.Handle
  Check ($p.WaitForExit(240000)) "Setup finished ($log)"
  Check ($p.ExitCode -eq 0) "Setup exit code $($p.ExitCode) ($log)"
}

StopKairos
if ($OldMsi) {
  $msi = (Resolve-Path $OldMsi).Path
  $m = Start-Process msiexec.exe -ArgumentList "/i `"$msi`" /qn /norestart" -Wait -PassThru
  Check ($m.ExitCode -eq 0 -and (Test-Path $oldExe)) "the old .msi build is installed"
  Start-Process $oldExe -ArgumentList "--hidden"
  Check (WaitFor 30 { Test-Path (Join-Path $data "activity.db") }) "the old build is running and recording"
  RunSetup "over-msi.log"
  Check (-not (Test-Path $oldExe)) "the old .msi build was removed"
  Check (Test-Path $exe) "the new build is installed"
  Check (WaitFor 30 { (Kairos).Count -gt 0 -and (Kairos)[0].Path -eq $exe }) "Kairos was started again from the new place"
  Check (Test-Path (Join-Path $data "activity.db")) "the records were kept"
} else {
  Write-Host "::warning::No older .msi was found, so moving from it was not tested."
  RunSetup "fresh.log"
  Check (Test-Path $exe) "a fresh install works"
  Start-Process $exe -ArgumentList "--hidden"
  Start-Sleep 15
}

# Installing over a running copy of this kind: the case that used to fail.
Start-Sleep 10
Check ((Kairos).Count -gt 0) "Kairos is running before the update"
$before = @((Kairos).Id)
RunSetup "over-running.log"
Check (Select-String -Path "$logs\over-running.log" -Pattern "Kairos quit when asked" -Quiet) "the running app saved and quit when asked"
Check (WaitFor 30 { (Kairos).Count -gt 0 -and @((Kairos).Id | Where-Object { $before -contains $_ }).Count -eq 0 }) "a new Kairos is running after the update"

# The app's own "Install now": Kairos starts Setup, is closed by it, and Setup must survive that and start it again.
StopKairos
$appLog = Join-Path $env:TEMP "kairos-setup.log"
Remove-Item $appLog -ErrorAction SilentlyContinue
$app = Start-Process $exe -ArgumentList "--run-setup", "`"$Setup`"" -PassThru
$done = WaitFor 180 { (Test-Path $appLog) -and (Select-String -Path $appLog -Pattern "Installation process succeeded" -Quiet) }
if (Test-Path $appLog) { Copy-Item $appLog "$logs\from-app.log" }
Check $done "an update started by the app finishes"
Check (WaitFor 30 { (Kairos).Count -gt 0 -and @((Kairos).Id | Where-Object { $_ -eq $app.Id }).Count -eq 0 }) "and Kairos is running again"

# The extension the app keeps for the browser.
$manifest = Join-Path $data "extension\manifest.json"
Check (WaitFor 30 { Test-Path $manifest }) "the app wrote the extension folder"
Write-Host "extension version: $((Get-Content $manifest | ConvertFrom-Json).version)"

# Uninstalling closes the app and keeps the records.
$u = Start-Process (Join-Path $dir "unins000.exe") -ArgumentList "/VERYSILENT", "/SUPPRESSMSGBOXES", "/NORESTART" -PassThru
$null = $u.Handle
Check ($u.WaitForExit(120000)) "uninstall finished"
Check (WaitFor 60 { -not (Test-Path $exe) }) "the program is gone"
Check (Test-Path (Join-Path $data "activity.db")) "the records are still there"
StopKairos
