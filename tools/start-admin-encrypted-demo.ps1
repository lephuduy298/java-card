param([switch]$ResetTransportAdmin,[switch]$ResumePrepared,[string]$MySqlHome='C:/Program Files/MySQL/MySQL Server 9.1',[string]$KitRoot='C:/JavaCardKit')
$ErrorActionPreference='Stop'
if(-not $ResetTransportAdmin){throw 'Explicit -ResetTransportAdmin is required: this permanently recreates transport_admin on 127.0.0.1:3306 without a backup.'}
$root=Split-Path $PSScriptRoot -Parent
if(-not $env:JAVA_HOME -or -not(Test-Path "$env:JAVA_HOME/bin/javac.exe")){$env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent}
$private=Join-Path $root '.local/admin-encrypted-demo'
$statePath=Join-Path $private 'state.json'
$resuming=Test-Path -LiteralPath $statePath
if($resuming -ne [bool]$ResumePrepared){throw 'Existing state requires explicit -ResumePrepared, limited to an untouched schema before runtime start.'}
$prepared=if($resuming){Get-Content $statePath -Raw | ConvertFrom-Json -AsHashtable -DateKind String}else{$null}
if($resuming -and ($prepared.phase -ne 'prepared' -or $prepared.database -ne 'transport_admin' -or $prepared.mysqlPort -ne 3306 -or $prepared.vmPid -ne 0 -or $prepared.runtimePid -ne 0)){throw 'Resume is only allowed before database reset/native/runtime start'}
$mysql=Join-Path $MySqlHome 'bin/mysql.exe'
$vmExe=Join-Path $KitRoot 'SDK/Tools/JCIDE/simulators/jcvm_Default.exe'
if(-not(Test-Path $mysql) -or -not(Test-Path $vmExe)){throw 'MySQL client or native simulator missing'}
if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {$_.LocalPort -in @(18768,19225,19226,19235,19750,19751)}){throw 'New demo ports occupied; no existing service was changed'}
$oldListener=Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue | Select-Object -First 1
if($oldListener){
 $oldBackend=Get-CimInstance Win32_Process -Filter ('ProcessId='+$oldListener.OwningProcess)
 if(-not $oldBackend.CommandLine.Contains('vn.transport.backend.TransportBackendApplication') -or -not $oldBackend.CommandLine.Contains('public_transport_card')){throw '8080 is not the expected project backend'}
 $oldStarted=(Get-Process -Id $oldBackend.ProcessId).StartTime.ToUniversalTime().ToString('o')
 if($resuming -and ($oldBackend.ProcessId -ne $prepared.oldBackendPid -or $oldStarted -ne $prepared.oldBackendStarted)){throw 'Original backend owner changed'}
}elseif(-not $resuming){throw 'Expected original backend8080 missing'}
New-Item -ItemType Directory -Force $private,(Join-Path $private 'classes'),(Join-Path $private 'vm'),(Join-Path $private 'web') | Out-Null
if(-not $resuming){Get-Process JCIDE,jcvm_Default -ErrorAction SilentlyContinue | Select-Object Id,ProcessName,@{N='started';E={$_.StartTime.ToUniversalTime().ToString('o')}} | ConvertTo-Json | Set-Content (Join-Path $private 'preserved-processes.json')}
$config=Get-Content (Join-Path $root 'backend/src/main/resources/application.yml') -Raw
$rootPassword=if($env:DB_PASSWORD){$env:DB_PASSWORD}else{[regex]::Match($config,'password:\s*\$\{DB_PASSWORD:([^}]+)\}').Groups[1].Value}
function Sql([string]$Query){
 $previous=$env:MYSQL_PWD
 try{$env:MYSQL_PWD=$rootPassword;$output=& $mysql --no-defaults --connect-timeout=5 --host=127.0.0.1 --port=3306 --user=root --batch --skip-column-names --execute=$Query;if($LASTEXITCODE -ne 0){throw 'SQL operation failed'};return $output}
 finally{$env:MYSQL_PWD=$previous}
}
$serverIdentity=Sql "SELECT CONCAT(@@port,':',@@server_uuid)"
if(-not $serverIdentity.StartsWith('3306:')){throw 'Unexpected server identity'}
if($resuming -and $prepared.serverIdentity -ne $serverIdentity){throw 'Prepared server identity mismatch'}
if([int](Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='transport_admin'") -eq 0){throw 'Expected existing transport_admin schema was not found'}
if([int](Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='transport_admin' AND table_name='encrypted_storage_version'") -ne 0){throw 'transport_admin already has an encryption marker; refused destructive repeat'}
if([int](Sql "SELECT COUNT(*) FROM mysql.user WHERE User='crypto_admin_demo'") -ne 0){throw 'Dedicated database account already exists; refused replacement'}
Push-Location $root
try{
 $repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
 & ./tools/build-applet.ps1 -KitRoot $KitRoot
 if($LASTEXITCODE -ne 0){throw 'CAP build failed before database reset'}
 & ./tools/web.ps1 build
 if($LASTEXITCODE -ne 0){throw 'Web build failed before database reset'}
 foreach($module in @('backend','desktop-app')){
  & mvn -B -ntp -f ($module+'/pom.xml') $repo '-DskipTests' compile dependency:build-classpath ('-Dmdep.outputFile='+(Join-Path $private ($module+'-classpath.txt'))) '-DincludeScope=runtime'
  if($LASTEXITCODE -ne 0){throw 'Java build failed before database reset'}
 }
 $gp=Join-Path $root '.local/plan54/native-jcvm/gp.jar'
 if((Get-FileHash $gp -Algorithm SHA256).Hash.ToLowerInvariant() -ne 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122'){throw 'Unexpected GlobalPlatformPro artifact'}
 $classpath=(Join-Path $root 'backend/target/classes')+';'+(Join-Path $root 'desktop-app/target/classes')+';'+(Join-Path $private 'classes')+';'+(Get-Content (Join-Path $private 'backend-classpath.txt') -Raw).Trim()+';'+(Get-Content (Join-Path $private 'desktop-app-classpath.txt') -Raw).Trim()+';'+$gp
 [IO.File]::WriteAllText((Join-Path $private 'runtime-classpath.txt'),$classpath)
 & javac -encoding UTF-8 -cp $classpath -d (Join-Path $private 'classes') integration-tests/NativeJcvmT0.java integration-tests/EncryptedDemoRuntime.java
 if($LASTEXITCODE -ne 0){throw 'Runtime compilation failed before reset'}
 $web=Join-Path $private 'web'
 foreach($asset in Get-ChildItem -LiteralPath (Join-Path $root 'admin-web/dist/transport-admin/browser')){Copy-Item -LiteralPath $asset.FullName -Destination $web -Recurse -Force}
 $replaced=0
 foreach($file in Get-ChildItem -LiteralPath $web -Filter '*.js'){$s=[IO.File]::ReadAllText($file.FullName);if($s.Contains('http://127.0.0.1:18768')){[IO.File]::WriteAllText($file.FullName,$s.Replace('http://127.0.0.1:18768','http://127.0.0.1:18768'));$replaced++}}
 if($replaced -ne 1){throw 'Expected one bridge URL in private web copy'}
 if(-not(Test-Path (Join-Path $private 'database.keys'))){& ./tools/new-database-key.ps1 -KeyFile (Join-Path $private 'database.keys');if($LASTEXITCODE -ne 0){throw 'Key provisioning failed'}}
 $state=[ordered]@{database='transport_admin';mysqlPort=3306;backendPort=8080;bridgePort=18768;nativePort=19225;serverIdentity=$serverIdentity;appPassword=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24));demoPassword='Demo-'+[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(12));terminalKey=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)).ToLowerInvariant();oldBackendPid=$oldBackend.ProcessId;oldBackendStarted=$oldStarted;phase='prepared';runtimePid=0;vmPid=0}
 if($resuming){$state=$prepared}
 function Save-State {$state | ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding utf8}
 Save-State
 $properties="deployment=transport_admin`ndb.url=jdbc:mysql://127.0.0.1:3306/transport_admin?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`ndb.password=$($state.appPassword)`ndemo.password=$($state.demoPassword)`nterminal.key=$($state.terminalKey)`n"
 [IO.File]::WriteAllText((Join-Path $private 'demo.properties'),$properties)
 [IO.File]::WriteAllText((Join-Path $private 'access.txt'),"Web: http://127.0.0.1:8080`nADMIN: demo_admin`nUSER: demo_user`nPassword: $($state.demoPassword)`nCard PIN after acceptance: 654321`nDatabase: transport_admin on 127.0.0.1:3306`nBridge: http://127.0.0.1:18768`nNative reader: JCIDE transport_admin (isolated TCP)`n")
 if((Sql "SELECT CONCAT(@@port,':',@@server_uuid)") -ne $serverIdentity){throw 'Server identity changed; no reset performed'}
 if($oldListener){
 $current=Get-CimInstance Win32_Process -Filter ('ProcessId='+$oldBackend.ProcessId)
 if(-not $current -or $current.CommandLine -ne $oldBackend.CommandLine -or (Get-Process -Id $oldBackend.ProcessId).StartTime.ToUniversalTime().ToString('o') -ne $oldStarted){throw 'Original backend owner changed; no reset performed'}
 Stop-Process -Id $oldBackend.ProcessId -ErrorAction Stop
 (Get-Process -Id $oldBackend.ProcessId -ErrorAction SilentlyContinue) | Wait-Process -Timeout 15 -ErrorAction SilentlyContinue
 }
 for($i=0;$i -lt 30;$i++){if(-not(Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue)){break};Start-Sleep -Milliseconds 200}
 if(Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue){throw '8080 still occupied; no reset performed'}
 $state.phase='reset-authorized';Save-State
 Sql ("DROP DATABASE ``transport_admin``; CREATE DATABASE ``transport_admin`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci; CREATE USER 'crypto_admin_demo'@'localhost' IDENTIFIED BY '"+$state.appPassword+"'; GRANT ALL PRIVILEGES ON ``transport_admin``.* TO 'crypto_admin_demo'@'localhost';") | Out-Null
 $state.phase='schema-empty';Save-State
 $vm=Start-Process -FilePath $vmExe -ArgumentList @('-pa','19225','-preader','19226','-pcl','19235','-pdb','19751','-pde','19750') -WorkingDirectory (Join-Path $private 'vm') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'vm/stdout.log') -RedirectStandardError (Join-Path $private 'vm/stderr.log')
 $state.vmPid=$vm.Id;$state.vmStarted=$vm.StartTime.ToUniversalTime().ToString('o');Save-State
 $ready=$false
 for($i=0;$i -lt 40;$i++){if(Get-NetTCPConnection -State Listen -LocalPort 19225 -ErrorAction SilentlyContinue | Where-Object {$_.OwningProcess -eq $vm.Id}){$ready=$true;break};Start-Sleep -Milliseconds 200}
 if(-not $ready){throw 'Owned VM failed to start'}
 $runtime=Start-Process -FilePath (Get-Command java).Source -ArgumentList @('-Dstdout.encoding=UTF-8','-Dstderr.encoding=UTF-8','-Dorg.slf4j.simpleLogger.defaultLogLevel=warn','-cp',('"'+$classpath+'"'),'EncryptedDemoRuntime',('"'+(Join-Path $private 'demo.properties')+'"')) -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'runtime.log') -RedirectStandardError (Join-Path $private 'runtime.stderr.log')
 $state.runtimePid=$runtime.Id;$state.runtimeStarted=$runtime.StartTime.ToUniversalTime().ToString('o');$state.phase='acceptance-running';Save-State
 Write-Output 'transport_admin:3306 recreated with authorization. Encrypted backend/native acceptance starting at http://127.0.0.1:8080. Original JCIDE and MySQL server preserved.'
}finally{Pop-Location}
