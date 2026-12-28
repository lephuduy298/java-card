param([string]$KitRoot='C:/JavaCardKit')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/native-demo'
$vmExe=Join-Path $KitRoot 'SDK/Tools/JCIDE/simulators/jcvm_Default.exe'
$statePath=Join-Path $private 'state.json'
New-Item -ItemType Directory -Force $private | Out-Null
$mutex=[Threading.Mutex]::new($false,'Local\TransportCard.NativeDemo19225')
$locked=$false
try{
 $locked=$mutex.WaitOne(15000)
 if(-not $locked){throw 'Another native VM startup is in progress'}
 $listener=Get-NetTCPConnection -State Listen -LocalPort 19225 -ErrorAction SilentlyContinue | Select-Object -First 1
 if($listener){
  $owned=$false
  foreach($candidate in @($statePath,(Join-Path $root '.local/admin-encrypted-demo/state.json'))){
   if(-not(Test-Path -LiteralPath $candidate)){continue}
   $rawState=Get-Content -LiteralPath $candidate -Raw
   $saved=if((Get-Command ConvertFrom-Json).Parameters.ContainsKey('DateKind')){
    $rawState | ConvertFrom-Json -DateKind String
   }else{
    $rawState | ConvertFrom-Json
   }
   if($saved.vmPid -ne $listener.OwningProcess -or -not $saved.vmStarted){continue}
   $process=Get-Process -Id $saved.vmPid -ErrorAction SilentlyContinue
   $details=Get-CimInstance Win32_Process -Filter ('ProcessId='+$saved.vmPid)
   if($process -and $process.StartTime.ToUniversalTime() -eq [DateTimeOffset]::Parse($saved.vmStarted).UtcDateTime -and $details.ExecutablePath -eq $vmExe.Replace('/','\') -and $details.CommandLine -match '-pa\s+19225(?:\s|$)'){
    if($candidate -eq $statePath -and $saved.phase -ne 'ready'){throw 'Owned VM did not finish initialization; inspect provision.log. It was not overwritten.'}
    $owned=$true;break
   }
  }
  if(-not $owned){throw 'Port19225 belongs to an unknown process; nothing changed'}
  Write-Output 'Owned VM19225 already running; no reset or CAP installation performed.'
  exit 0
 }
 if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {$_.LocalPort -in @(19226,19235,19750,19751)}){throw 'A native demo auxiliary port is occupied; nothing changed'}
 $gp=Join-Path $root '.local/plan54/native-jcvm/gp.jar'
 $cap=Join-Path $root 'card-applet/bin/vn/transport/card/javacard/card.cap'
 if(-not(Test-Path $vmExe) -or -not(Test-Path $cap) -or -not(Test-Path $gp)){throw 'Native simulator, production CAP or local GP dependency missing'}
 if((Get-FileHash $gp -Algorithm SHA256).Hash.ToLowerInvariant() -ne 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122'){throw 'Unexpected GP dependency checksum'}
 $classes=Join-Path $private 'classes'
 New-Item -ItemType Directory -Force $classes | Out-Null
 & javac -encoding UTF-8 -cp $gp -d $classes (Join-Path $root 'integration-tests/NativeJcvmT0.java') (Join-Path $root 'integration-tests/OwnedNativeDemoProvisioner.java')
 if($LASTEXITCODE -ne 0){throw 'Native CAP loader compilation failed before VM startup'}
 Get-Process JCIDE,jcvm_Default -ErrorAction SilentlyContinue | Select-Object Id,ProcessName,@{N='started';E={$_.StartTime.ToUniversalTime().ToString('o')}} | ConvertTo-Json | Set-Content (Join-Path $private 'preserved-processes.json')
 $work=Join-Path $private ('vm/'+[Guid]::NewGuid().ToString('N'))
 New-Item -ItemType Directory -Force $work | Out-Null
 $vm=Start-Process -FilePath $vmExe -ArgumentList @('-pa','19225','-preader','19226','-pcl','19235','-pdb','19751','-pde','19750') -WorkingDirectory $work -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $work 'stdout.log') -RedirectStandardError (Join-Path $work 'stderr.log')
 $state=[ordered]@{vmPid=$vm.Id;vmStarted=$vm.StartTime.ToUniversalTime().ToString('o');nativePort=19225;phase='starting';directory=$work;capSha256=(Get-FileHash $cap -Algorithm SHA256).Hash.ToLowerInvariant()}
 $state|ConvertTo-Json|Set-Content $statePath
 $ready=$false
 for($i=0;$i -lt 40;$i++){if(Get-NetTCPConnection -State Listen -LocalPort 19225 -ErrorAction SilentlyContinue | Where-Object {$_.OwningProcess -eq $vm.Id}){$ready=$true;break};Start-Sleep -Milliseconds 200}
 if(-not $ready){throw 'Owned VM failed to listen'}
 & java '-Dorg.slf4j.simpleLogger.defaultLogLevel=warn' -cp ($classes+';'+$gp) OwnedNativeDemoProvisioner $cap *> (Join-Path $private 'provision.log')
 if($LASTEXITCODE -ne 0){throw 'CAP provisioning failed; see .local/native-demo/provision.log. Existing sessions and database untouched.'}
 $state.phase='ready';$state|ConvertTo-Json|Set-Content $statePath
 Write-Output 'New owned VM19225 ready with production encrypted CAP. Issue a new demo card on the web; existing database and JCIDE session unchanged.'
}finally{if($locked){$mutex.ReleaseMutex()};$mutex.Dispose()}
