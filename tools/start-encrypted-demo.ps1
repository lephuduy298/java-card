param([string]$MySqlHome='C:/Program Files/MySQL/MySQL Server 9.1',[string]$KitRoot='C:/JavaCardKit',[switch]$ResumeSetup)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/encrypted-demo'
$data=Join-Path $private 'mysql/data'
$statePath=Join-Path $private 'state.json'
$mysql=Join-Path $MySqlHome 'bin/mysql.exe'
$mysqld=Join-Path $MySqlHome 'bin/mysqld.exe'
$ports=@(3312,18195,18767,19125,19126,19135,19650,19651)
$hasState=Test-Path -LiteralPath $statePath
if($hasState -and -not $ResumeSetup){throw 'Demo state already exists. Use its status/logs; no existing demo was overwritten.'}
if($ResumeSetup -and -not $hasState){throw 'No owned demo setup state to resume'}
$checkPorts=if($ResumeSetup){$ports | Where-Object {$_ -ne 3312}}else{$ports}
if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {$_.LocalPort -in $checkPorts}){throw 'A separate demo port is occupied; nothing changed.'}
if((Test-Path -LiteralPath $data) -and -not $hasState){throw 'Demo data directory already exists without state; refused changes.'}
if(-not(Test-Path -LiteralPath $mysqld)){throw 'MySQL binary missing'}
if(-not(Test-Path -LiteralPath (Join-Path $KitRoot 'SDK/Tools/JCIDE/simulators/jcvm_Default.exe'))){throw 'JCIDE native VM missing'}
New-Item -ItemType Directory -Force $private,(Join-Path $private 'mysql'),(Join-Path $private 'vm'),(Join-Path $private 'classes') | Out-Null
$before=@(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {$_.LocalPort -in @(3306,3307,3311,8080,4200,8765)} | Select-Object LocalAddress,LocalPort,OwningProcess)
if(-not $hasState){$before | ConvertTo-Json | Set-Content (Join-Path $private 'existing-ports-before.json')}
$original=@(Get-CimInstance Win32_Process | Where-Object {$_.Name -in @('JCIDE.exe','jcvm_Default.exe','mysqld.exe')} | Select-Object ProcessId,Name,ExecutablePath)
if(-not $hasState){$original | ConvertTo-Json | Set-Content (Join-Path $private 'existing-processes-before.json')}
$state=[ordered]@{database='transport_crypto_demo';mysqlPort=3312;backendPort=18195;bridgePort=18767;nativePort=19125;rootPassword=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24));appPassword=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24));demoPassword='Demo-'+[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(12));terminalKey=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)).ToLowerInvariant();mysqlPid=0;vmPid=0;runtimePid=0}
function Save-State {$state | ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding utf8}
$state['mysqlStarted']='';$state['vmStarted']='';$state['runtimeStarted']=''
if($hasState){$state=Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json -AsHashtable -DateKind String;if($state.database -ne 'transport_crypto_demo' -or $state.mysqlPort -ne 3312 -or $state.vmPid -ne 0 -or $state.runtimePid -ne 0){throw 'Setup resume limited to the owned pre-runtime MySQL stage'}}
Save-State
Push-Location $root
try{
 if(-not(Test-Path -LiteralPath (Join-Path $data 'mysql'))){
  & $mysqld --no-defaults --initialize-insecure "--basedir=$MySqlHome" "--datadir=$data" "--log-error=$(Join-Path $private 'mysql/initialize.log')"
  if($LASTEXITCODE -ne 0){throw 'New demo MySQL initialization failed'}
 }
 if(-not(Get-NetTCPConnection -State Listen -LocalPort 3312 -ErrorAction SilentlyContinue)){
  $databaseProcess=Start-Process -FilePath $mysqld -ArgumentList @('--no-defaults','--console',"--basedir=`"$MySqlHome`"","--datadir=`"$data`"",'--bind-address=127.0.0.1','--port=3312','--mysqlx=OFF',"--log-error=`"$(Join-Path $private 'mysql/server.log')`"") -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'mysql/stdout.log') -RedirectStandardError (Join-Path $private 'mysql/stderr.log')
 }
 $ready=$false
 for($i=0;$i -lt 50;$i++){
  $listener=Get-NetTCPConnection -State Listen -LocalPort 3312 -ErrorAction SilentlyContinue | Select-Object -First 1
  if($listener){$owner=Get-CimInstance Win32_Process -Filter ('ProcessId='+$listener.OwningProcess);if([IO.Path]::GetFullPath($owner.ExecutablePath) -eq [IO.Path]::GetFullPath($mysqld) -and $owner.CommandLine.Contains($data)){$databaseProcess=Get-Process -Id $listener.OwningProcess;$ready=$true;break}else{throw 'Port3312 owner is not the explicit demo datadir'}};Start-Sleep -Milliseconds 300
 }
 if(-not $ready){throw 'New demo MySQL did not listen on3312'}
 $state.mysqlPid=$databaseProcess.Id;$state['mysqlStarted']=$databaseProcess.StartTime.ToUniversalTime().ToString('o');Save-State
 $previous=$env:MYSQL_PWD
 try{
  $env:MYSQL_PWD=if($state.provisioned){$state.rootPassword}else{''}
  $actual=& $mysql --no-defaults --host=127.0.0.1 --port=3312 --user=root --batch --skip-column-names '--execute=SELECT @@datadir'
  if($LASTEXITCODE -ne 0 -or [IO.Path]::GetFullPath($actual.Trim()).TrimEnd('\','/') -ne [IO.Path]::GetFullPath($data).TrimEnd('\','/')){throw 'Unexpected MySQL datadir; refused provisioning'}
  if(-not $state.provisioned){
   $sql="CREATE DATABASE transport_crypto_demo CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`nCREATE USER 'crypto_demo'@'localhost' IDENTIFIED BY '$($state.appPassword)';`nGRANT ALL PRIVILEGES ON transport_crypto_demo.* TO 'crypto_demo'@'localhost';`nALTER USER 'root'@'localhost' IDENTIFIED BY '$($state.rootPassword)';"
   $sql | & $mysql --no-defaults --host=127.0.0.1 --port=3312 --user=root
   if($LASTEXITCODE -ne 0){throw 'New demo schema provisioning failed'}
   $state['provisioned']=$true;Save-State
  }
 }finally{$env:MYSQL_PWD=$previous}
 if(-not(Test-Path -LiteralPath (Join-Path $private 'database.keys'))){& ./tools/new-database-key.ps1 -KeyFile (Join-Path $private 'database.keys');if($LASTEXITCODE -ne 0){throw 'Demo database key provisioning failed'}}
 & ./tools/build-applet.ps1 -KitRoot $KitRoot
 if($LASTEXITCODE -ne 0){throw 'Demo CAP build failed'}
 & ./tools/web.ps1 build
 if($LASTEXITCODE -ne 0){throw 'Demo web build failed'}
 $web=Join-Path $private 'web'
 New-Item -ItemType Directory -Force $web | Out-Null
 foreach($asset in (Get-ChildItem -LiteralPath (Join-Path $root 'admin-web/dist/transport-admin/browser'))){Copy-Item -LiteralPath $asset.FullName -Destination $web -Recurse -Force}
 $replaced=0
 foreach($file in (Get-ChildItem -LiteralPath $web -Filter '*.js')){
  $text=[IO.File]::ReadAllText($file.FullName)
  if($text.Contains('http://127.0.0.1:18768')){[IO.File]::WriteAllText($file.FullName,$text.Replace('http://127.0.0.1:18768','http://127.0.0.1:18767'));$replaced++}
 }
 if($replaced -ne 1){throw 'Could not configure exactly one bridge URL in the isolated demo web copy'}
 $repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
 foreach($module in @('backend','desktop-app')){
  & mvn -B -ntp -f ($module+'/pom.xml') $repo '-DskipTests' compile dependency:build-classpath ('-Dmdep.outputFile='+(Join-Path $private ($module+'-classpath.txt'))) '-DincludeScope=runtime'
  if($LASTEXITCODE -ne 0){throw "Demo $module compilation failed"}
 }
 $gp=Join-Path $root '.local/plan54/native-jcvm/gp.jar'
 if((Get-FileHash -LiteralPath $gp -Algorithm SHA256).Hash.ToLowerInvariant() -ne 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122'){throw 'GP checksum mismatch'}
 $classpath=(Join-Path $root 'backend/target/classes')+';'+(Join-Path $root 'desktop-app/target/classes')+';'+(Join-Path $private 'classes')+';'+(Get-Content (Join-Path $private 'backend-classpath.txt') -Raw).Trim()+';'+(Get-Content (Join-Path $private 'desktop-app-classpath.txt') -Raw).Trim()+';'+$gp
 [IO.File]::WriteAllText((Join-Path $private 'runtime-classpath.txt'),$classpath)
 & javac -encoding UTF-8 -cp $classpath -d (Join-Path $private 'classes') integration-tests/NativeJcvmT0.java integration-tests/EncryptedDemoRuntime.java
 if($LASTEXITCODE -ne 0){throw 'Native demo runtime compile failed'}
 $properties="db.url=jdbc:mysql://127.0.0.1:3312/transport_crypto_demo?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`ndb.password=$($state.appPassword)`ndemo.password=$($state.demoPassword)`nterminal.key=$($state.terminalKey)`n"
 [IO.File]::WriteAllText((Join-Path $private 'demo.properties'),$properties)
 [IO.File]::WriteAllText((Join-Path $private 'access.txt'),"Web: http://127.0.0.1:18195`nADMIN: demo_admin`nUSER: demo_user`nPassword: $($state.demoPassword)`nCard PIN after acceptance: 654321`nBridge: http://127.0.0.1:18767`nNative reader: JCIDE encrypted demo (isolated TCP)`n")
 $vm=Start-Process -FilePath (Join-Path $KitRoot 'SDK/Tools/JCIDE/simulators/jcvm_Default.exe') -ArgumentList @('-pa','19125','-preader','19126','-pcl','19135','-pdb','19651','-pde','19650') -WorkingDirectory (Join-Path $private 'vm') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'vm/stdout.log') -RedirectStandardError (Join-Path $private 'vm/stderr.log')
 $state.vmPid=$vm.Id;$state.vmStarted=$vm.StartTime.ToUniversalTime().ToString('o');Save-State
 $ready=$false
 for($i=0;$i -lt 50;$i++){if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {$_.LocalPort -eq 19125 -and $_.OwningProcess -eq $vm.Id}){$ready=$true;break};Start-Sleep -Milliseconds 200}
 if(-not $ready){throw 'Isolated demo VM did not listen'}
 $runtime=Start-Process -FilePath (Get-Command java).Source -ArgumentList @('-Dstdout.encoding=UTF-8','-Dstderr.encoding=UTF-8','-Dorg.slf4j.simpleLogger.defaultLogLevel=warn','-cp',('"'+$classpath+'"'),'EncryptedDemoRuntime',('"'+(Join-Path $private 'demo.properties')+'"')) -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'runtime.log') -RedirectStandardError (Join-Path $private 'runtime.stderr.log')
 $state.runtimePid=$runtime.Id;$state.runtimeStarted=$runtime.StartTime.ToUniversalTime().ToString('o');Save-State
 Write-Output 'Started isolated encrypted demo. Acceptance is running; see .local/encrypted-demo/runtime.log and acceptance.json. No existing JCIDE/server was changed.'
}finally{Pop-Location}
