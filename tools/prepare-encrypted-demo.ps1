param([ValidateSet('test','demo')][string]$Environment='test',[string]$MySqlHome='C:/Program Files/MySQL/MySQL Server 9.1')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/plan54/mysql'
$data=Join-Path $private 'data'
$statePath=Join-Path $private 'state.json'
$mysqld=Join-Path $MySqlHome 'bin/mysqld.exe'
$mysql=Join-Path $MySqlHome 'bin/mysql.exe'
$port=3311
$database=if($Environment -eq 'test'){'transport_crypto_test'}else{'transport_crypto_demo'}
if($database -notin @('transport_crypto_test','transport_crypto_demo')){throw 'Unexpected target database'}
if(-not(Test-Path -LiteralPath $mysqld)){throw 'MySQL binaries not found'}
New-Item -ItemType Directory -Force $private | Out-Null
function Test-CryptoPort {
 $client=[Net.Sockets.TcpClient]::new()
 try{$client.Connect('127.0.0.1',$port);return $true}catch{return $false}finally{$client.Dispose()}
}
if(-not(Test-Path -LiteralPath $statePath)){
 if(Test-CryptoPort){throw 'Port 3311 is already in use by an unknown server; nothing changed.'}
 if(Test-Path -LiteralPath $data){throw 'Data directory exists without provisioning state; inspect before continuing.'}
 $state=[ordered]@{port=$port;rootPassword=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24));appPassword=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(24));provisioned=$false}
 $state | ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding utf8
}
$state=Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
if(-not(Test-Path -LiteralPath (Join-Path $data 'mysql'))){
 & $mysqld --no-defaults --initialize-insecure "--basedir=$MySqlHome" "--datadir=$data" "--log-error=$(Join-Path $private 'initialize.log')"
 if($LASTEXITCODE -ne 0){throw 'Isolated MySQL initialization failed; inspect .local/plan54/mysql/initialize.log'}
}
if(-not(Test-CryptoPort)){
 $argsList=@('--no-defaults','--console',"--basedir=`"$MySqlHome`"","--datadir=`"$data`"",'--bind-address=127.0.0.1',"--port=$port",'--mysqlx=OFF',"--log-error=`"$(Join-Path $private 'server.log')`"")
 Start-Process -FilePath $mysqld -ArgumentList $argsList -WindowStyle Hidden -RedirectStandardOutput (Join-Path $private 'stdout.log') -RedirectStandardError (Join-Path $private 'stderr.log') | Out-Null
 for($attempt=0;$attempt -lt 25 -and -not(Test-CryptoPort);$attempt++){Start-Sleep -Milliseconds 400}
 if(-not(Test-CryptoPort)){throw 'Isolated MySQL did not start; inspect server.log'}
}
$previousPwd=$env:MYSQL_PWD
try{
 $env:MYSQL_PWD=if($state.provisioned){$state.rootPassword}else{''}
 $actual=& $mysql --no-defaults --connect-timeout=5 --host=127.0.0.1 --port=$port --user=root --batch --skip-column-names '--execute=SELECT @@datadir'
 if($LASTEXITCODE -ne 0){throw 'Cannot identify isolated MySQL server'}
 if([IO.Path]::GetFullPath($actual.Trim()).TrimEnd('\','/') -ne [IO.Path]::GetFullPath($data).TrimEnd('\','/')){throw 'Unexpected data directory; refused changes'}
 $sql="CREATE DATABASE IF NOT EXISTS $database CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`nCREATE USER IF NOT EXISTS 'crypto_app'@'localhost' IDENTIFIED BY '$($state.appPassword)';`nGRANT ALL PRIVILEGES ON $database.* TO 'crypto_app'@'localhost';"
 if(-not $state.provisioned){$sql+="`nALTER USER 'root'@'localhost' IDENTIFIED BY '$($state.rootPassword)';"}
 $sql | & $mysql --no-defaults --connect-timeout=5 --host=127.0.0.1 --port=$port --user=root
 if($LASTEXITCODE -ne 0){throw 'Isolated schema provisioning failed'}
 $state.provisioned=$true;$state | ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding utf8
}finally{$env:MYSQL_PWD=$previousPwd}
Write-Host "Prepared isolated $database on 127.0.0.1:$port. Existing servers, schemas and JCIDE are unchanged. Credentials are in ignored .local/plan54/mysql/state.json."
