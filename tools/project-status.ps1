$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/normal-run'
foreach($port in @(8080,4200,18768,19225)){
 $listener=Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | Select-Object -First 1
 if(-not $listener){throw ('Service not running at '+$port)}
 Write-Output ('RUNNING '+$port+' PID='+$listener.OwningProcess)
}
if((Invoke-RestMethod 'http://127.0.0.1:8080/api/v1/health' -TimeoutSec 5).status -ne 'UP'){throw 'Backend health failed'}
if((Invoke-WebRequest 'http://127.0.0.1:4200' -Method Head -TimeoutSec 5).StatusCode -ne 200){throw 'Web unavailable'}
$bridge=Invoke-RestMethod 'http://127.0.0.1:18768/bridge/status' -Headers @{Origin='http://127.0.0.1:4200'} -TimeoutSec 5
if($bridge.backend -ne 'http://127.0.0.1:8080' -or $bridge.terminalId -ne 'LOCAL-COUNTER-01' -or $bridge.readers -notcontains 'JCIDE transport_admin (isolated TCP)'){throw 'Wrong bridge/reader/credentials'}
$preserved=Join-Path $root '.local/native-demo/preserved-processes.json'
if(-not(Test-Path -LiteralPath $preserved)){$preserved=Join-Path $root '.local/admin-encrypted-demo/preserved-processes.json'}
foreach($old in (Get-Content $preserved -Raw | ConvertFrom-Json -DateKind String)){
 $process=Get-Process -Id $old.Id -ErrorAction SilentlyContinue
 if(-not $process -or $process.StartTime.ToUniversalTime() -ne [DateTimeOffset]::Parse($old.started).UtcDateTime){throw ('Preserved JCIDE session changed: '+$old.Id)}
 Write-Output ('PRESERVED '+$old.ProcessName+' PID='+$old.Id)
}
Write-Output 'Services ready; DB transport_admin:3306; original admin; isolated native reader19225. Check current card state in JavaFX; a fresh VM contains an unissued card.'
Write-Output 'Web http://127.0.0.1:4200. Key files must be retained. No destructive startup command is required.'
