$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/encrypted-demo'
$state=Get-Content -LiteralPath (Join-Path $private 'state.json') -Raw | ConvertFrom-Json -DateKind String
foreach($entry in @(@{Port=3312;Pid=$state.mysqlPid;Started=$state.mysqlStarted},@{Port=19125;Pid=$state.vmPid;Started=$state.vmStarted},@{Port=18195;Pid=$state.runtimePid;Started=$state.runtimeStarted},@{Port=18767;Pid=$state.runtimePid;Started=$state.runtimeStarted})){
 $listener=Get-NetTCPConnection -State Listen -LocalPort $entry.Port -ErrorAction SilentlyContinue | Where-Object {$_.OwningProcess -eq $entry.Pid}
 $process=Get-Process -Id $entry.Pid -ErrorAction SilentlyContinue
 if(-not $listener -or -not $process -or $process.StartTime.ToUniversalTime() -ne [DateTimeOffset]::Parse($entry.Started).UtcDateTime){throw ('Demo service not available/owner changed at port '+$entry.Port)}
 Write-Output ('RUNNING demo port '+$entry.Port+' PID='+$entry.Pid)
}
$web=Invoke-WebRequest -Uri 'http://127.0.0.1:18195/' -Method Head -TimeoutSec 5
if($web.StatusCode -ne 200){throw 'Demo web unavailable'}
$bridge=Invoke-RestMethod -Uri 'http://127.0.0.1:18767/bridge/status' -Headers @{Origin='http://127.0.0.1:18195'} -TimeoutSec 5
if($bridge.backend -ne 'http://127.0.0.1:18195' -or $bridge.terminalId -ne 'CRYPTO-DEMO-COUNTER'){throw 'Wrong bridge instance'}
Write-Output ('Web: http://127.0.0.1:18195; reader: '+($bridge.readers -join ', '))
$result=Get-Content -LiteralPath (Join-Path $private 'acceptance.json') -Raw | ConvertFrom-Json
Write-Output ('Acceptance: '+$result.status+'; card: '+$result.cardCode+'; accepted balance: '+$result.balance)
Write-Output 'Login details: .local/encrypted-demo/access.txt (not printed).'
