$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/admin-encrypted-demo'
$state=Get-Content (Join-Path $private 'state.json') -Raw | ConvertFrom-Json -DateKind String
if($state.database -ne 'transport_admin' -or $state.mysqlPort -ne 3306){throw 'Unexpected deployment state'}
foreach($entry in @(@{Port=8080;Pid=$state.runtimePid;Started=$state.runtimeStarted},@{Port=18768;Pid=$state.runtimePid;Started=$state.runtimeStarted},@{Port=19225;Pid=$state.vmPid;Started=$state.vmStarted})){
 $listener=Get-NetTCPConnection -State Listen -LocalPort $entry.Port -ErrorAction SilentlyContinue | Where-Object {$_.OwningProcess -eq $entry.Pid}
 $process=Get-Process -Id $entry.Pid -ErrorAction SilentlyContinue
 if(-not $listener -or -not $process -or $process.StartTime.ToUniversalTime() -ne [DateTimeOffset]::Parse($entry.Started).UtcDateTime){throw ('Demo process missing/changed at '+$entry.Port)}
 Write-Output ('RUNNING port '+$entry.Port+' PID='+$entry.Pid)
}
$previous=$env:MYSQL_PWD
try{
 $env:MYSQL_PWD=$state.appPassword
 & 'C:/Program Files/MySQL/MySQL Server 9.1/bin/mysql.exe' --no-defaults --host=127.0.0.1 --port=3306 --user=crypto_admin_demo --database=transport_admin --batch '--execute=SELECT @@port AS mysql_port,DATABASE() AS schema_name; SELECT version AS encrypted_version FROM encrypted_storage_version; SELECT COUNT(*) AS profiles,COALESCE(SUM(full_name NOT LIKE ''tdb1:%''),0) AS plain_names,COALESCE(SUM(phone_number NOT LIKE ''tdb1:%''),0) AS plain_phones FROM card_profiles; SELECT COUNT(*) AS wallets,COALESCE(SUM(balance NOT LIKE ''tdb1:%''),0) AS plain_balances FROM card_wallets;'
 if($LASTEXITCODE -ne 0){throw 'Database validation failed'}
}finally{$env:MYSQL_PWD=$previous}
if((Invoke-WebRequest 'http://127.0.0.1:8080/' -Method Head -TimeoutSec 5).StatusCode -ne 200){throw 'Web unavailable'}
$bridge=Invoke-RestMethod 'http://127.0.0.1:18768/bridge/status' -Headers @{Origin='http://127.0.0.1:8080'} -TimeoutSec 5
if($bridge.backend -ne 'http://127.0.0.1:8080' -or $bridge.readers -notcontains 'JCIDE transport_admin (isolated TCP)'){throw 'Unexpected bridge'}
foreach($old in (Get-Content (Join-Path $private 'preserved-processes.json') -Raw | ConvertFrom-Json -DateKind String)){
 $process=Get-Process -Id $old.Id -ErrorAction SilentlyContinue
 if(-not $process -or $process.StartTime.ToUniversalTime() -ne [DateTimeOffset]::Parse($old.started).UtcDateTime){throw ('Preserved JCIDE process changed: '+$old.Id)}
 Write-Output ('PRESERVED '+$old.ProcessName+' PID='+$old.Id)
}
$result=Get-Content (Join-Path $private 'acceptance.json') -Raw | ConvertFrom-Json
if($result.status -ne 'PASS' -or $result.database -ne 'transport_admin' -or $result.mysqlPort -ne 3306){throw 'Acceptance not passed on the requested database'}
Write-Output ('Acceptance PASS; card '+$result.cardCode+'; accepted balance '+$result.balance)
Write-Output 'Web http://127.0.0.1:8080; credentials in .local/admin-encrypted-demo/access.txt (not printed).'
