param(
    [ValidateSet('start','stop','status')][string]$Action = 'start',
    [string]$MySqlHome = 'C:\Program Files\MySQL\MySQL Server 9.1'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$localDir = Join-Path $root '.local'
$stateFile = Join-Path $localDir 'local-stack.json'
$dataDir = Join-Path $localDir 'mysql-data'
$mysqlExe = Join-Path $MySqlHome 'bin/mysql.exe'
$serverExe = Join-Path $MySqlHome 'bin/mysqld.exe'
$adminExe = Join-Path $MySqlHome 'bin/mysqladmin.exe'
function New-Secret { [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(24)) }
function Test-Port {
    $client = [System.Net.Sockets.TcpClient]::new()
    try { $client.Connect('127.0.0.1',3307); return $true } catch { return $false } finally { $client.Dispose() }
}
if ($Action -eq 'status') {
    Write-Host ('Local MySQL port 3307: ' + $(if (Test-Port) { 'LISTENING' } else { 'STOPPED' }))
    exit 0
}
if (-not (Test-Path -LiteralPath $serverExe)) { throw 'MySQL binaries not found. Pass -MySqlHome with the installation directory.' }
if ($Action -eq 'stop') {
    if (-not (Test-Path -LiteralPath $stateFile)) { throw 'No project-local MySQL state. Refusing to stop an unknown server.' }
    $state = Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
    $previous = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $state.mysqlRootPassword
        $actual = & $mysqlExe --no-defaults --host=127.0.0.1 --port=3307 --user=root --batch --skip-column-names --execute='SELECT @@datadir'
        if ($LASTEXITCODE -ne 0) { throw 'Cannot verify the local database process.' }
        if ([System.IO.Path]::GetFullPath($actual.Trim()).TrimEnd('\','/') -ne [System.IO.Path]::GetFullPath($dataDir).TrimEnd('\','/')) {
            throw 'Server data directory is not this project. Refusing shutdown.'
        }
        & $adminExe --no-defaults --host=127.0.0.1 --port=3307 --user=root shutdown
        if ($LASTEXITCODE -ne 0) { throw 'Local database shutdown failed.' }
        Write-Host 'Project-local MySQL stopped.'
    } finally { $env:MYSQL_PWD = $previous }
    exit 0
}
New-Item -ItemType Directory -Force $localDir | Out-Null
if (Test-Path -LiteralPath $stateFile) {
    $state = Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
} else {
    if (Test-Port) { throw 'Port 3307 is occupied by an unknown process. No changes made.' }
    if (Test-Path -LiteralPath $dataDir) { throw 'Untracked MySQL data exists. Inspect .local/mysql-data before retrying; it will not be deleted automatically.' }
    $state = [PSCustomObject]@{ mysqlRootPassword=New-Secret; dbPassword=New-Secret; adminUsername='admin'; adminPassword=New-Secret; provisioned=$false }
    $state | ConvertTo-Json | Set-Content -LiteralPath $stateFile -Encoding utf8
}
if (-not (Test-Path -LiteralPath $dataDir)) {
    & $serverExe --no-defaults --initialize-insecure "--basedir=$MySqlHome" "--datadir=$dataDir" "--log-error=$(Join-Path $localDir 'mysql-initialize.log')"
    if ($LASTEXITCODE -ne 0) { throw 'Local MySQL initialization failed; inspect .local/mysql-initialize.log.' }
}
if (-not (Test-Port)) {
    $arguments = @('--no-defaults', "--basedir=`"$MySqlHome`"", "--datadir=`"$dataDir`"", '--port=3307', '--bind-address=127.0.0.1', '--mysqlx=OFF', "--log-error=`"$(Join-Path $localDir 'mysql-server.log')`"")
    Start-Process -FilePath $serverExe -ArgumentList $arguments -WindowStyle Hidden | Out-Null
    $ready = $false
    for ($attempt=0; $attempt -lt 30; $attempt++) {
        if (Test-Port) { $ready=$true; break }
        Start-Sleep -Milliseconds 500
    }
    if (-not $ready) { throw 'Local MySQL did not start. Inspect .local/mysql-server.log.' }
}
$previous = $env:MYSQL_PWD
try {
    $env:MYSQL_PWD = $(if($state.provisioned) { $state.mysqlRootPassword } else { '' })
    $actual = & $mysqlExe --no-defaults --host=127.0.0.1 --port=3307 --user=root --batch --skip-column-names --execute='SELECT @@datadir'
    if ($LASTEXITCODE -ne 0) { throw 'Cannot authenticate project-local MySQL. Inspect local state, do not reset an existing server.' }
    if ([System.IO.Path]::GetFullPath($actual.Trim()).TrimEnd('\','/') -ne [System.IO.Path]::GetFullPath($dataDir).TrimEnd('\','/')) { throw 'Unexpected MySQL data directory. No schema changes made.' }
    if (-not $state.provisioned) {
        $sql = @"
CREATE DATABASE IF NOT EXISTS transport_admin CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS transport_admin_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'transport_app'@'localhost' IDENTIFIED BY '$($state.dbPassword)';
GRANT ALL PRIVILEGES ON transport_admin.* TO 'transport_app'@'localhost';
GRANT ALL PRIVILEGES ON transport_admin_test.* TO 'transport_app'@'localhost';
ALTER USER 'root'@'localhost' IDENTIFIED BY '$($state.mysqlRootPassword)';
"@
        $sql | & $mysqlExe --no-defaults --host=127.0.0.1 --port=3307 --user=root
        if ($LASTEXITCODE -ne 0) { throw 'Database provisioning failed; inspect local state before retrying.' }
        $state.provisioned = $true
        $state | ConvertTo-Json | Set-Content -LiteralPath $stateFile -Encoding utf8
    }
} finally { $env:MYSQL_PWD = $previous }
Write-Host 'Project-local MySQL is ready on 127.0.0.1:3307 (transport_admin / transport_admin_test).'
Write-Host 'Generated local credentials are in ignored .local/local-stack.json. Passwords are not printed.'
