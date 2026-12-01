param([ValidateSet('test','run','package')][string]$Action = 'test', [switch]$UseProjectMySql)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
if (-not $env:JAVA_HOME -or -not (Test-Path "$env:JAVA_HOME/bin/javac.exe")) {
    $env:JAVA_HOME = Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent
}
$stateFile = Join-Path $root '.local/local-stack.json'
if ($UseProjectMySql -and -not (Test-Path -LiteralPath $stateFile)) {
    throw 'Project-local MySQL state missing. Start tools/mysql-local.ps1 first, or configure your existing database in the IDE.'
}
if (($UseProjectMySql -or ($Action -eq 'test' -and -not $env:TEST_DB_URL)) -and (Test-Path -LiteralPath $stateFile)) {
    $state = Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
    if ($UseProjectMySql) {
        if ($env:DB_URL -and $env:DB_URL -notmatch '^jdbc:mysql://127\.0\.0\.1:3307/transport_admin(?:\?|$)') {
            throw 'DB_URL conflicts with -UseProjectMySql. Remove the conflicting override or run without this switch.'
        }
        $env:DB_URL = 'jdbc:mysql://127.0.0.1:3307/transport_admin?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
    }
    if (-not $env:DB_PASSWORD) { $env:DB_PASSWORD = $state.dbPassword }
    if ($Action -eq 'run' -and -not $env:BOOTSTRAP_ADMIN_USERNAME) {
        $env:BOOTSTRAP_ADMIN_USERNAME = $state.adminUsername
        $env:BOOTSTRAP_ADMIN_PASSWORD = $state.adminPassword
    }
}
$repo = '-Dmaven.repo.local=' + (Join-Path $root '.m2')
$pom = Join-Path $root 'backend/pom.xml'
switch ($Action) {
    'test' { & mvn -B -ntp -f $pom $repo test }
    'package' { & mvn -B -ntp -f $pom $repo -DskipTests package }
    'run' { & mvn -B -ntp -f $pom $repo spring-boot:run }
}
if ($LASTEXITCODE -ne 0) { throw "Backend action failed: $Action (exit $LASTEXITCODE)" }
