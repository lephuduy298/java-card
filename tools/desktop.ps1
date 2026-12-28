param([ValidateSet('test','run','probe')][string]$Action = 'test', [int]$Reader = 0, [switch]$Profile, [switch]$CreditSupport)
$ErrorActionPreference = 'Stop'
if ($Profile -and $CreditSupport) { throw 'Choose either Profile or CreditSupport for a probe.' }
$root = Split-Path $PSScriptRoot -Parent
if (-not $env:JAVA_HOME -or -not (Test-Path "$env:JAVA_HOME/bin/javac.exe")) {
    $env:JAVA_HOME = Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent
}
$pom = Join-Path $root 'desktop-app/pom.xml'
$repo = '-Dmaven.repo.local=' + (Join-Path $root '.m2')
switch ($Action) {
    'test' { & mvn -B -ntp -f $pom $repo test }
    'run' { & mvn -B -ntp -f $pom $repo javafx:run }
    'probe' {
        & mvn -B -ntp -f $pom $repo -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Desktop build failed' }
        $arguments = @('-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8', '-cp', (Join-Path $root 'desktop-app/target/classes'), 'vn.transport.desktop.application.PcscProbe', "$Reader")
        if ($Profile) { $arguments += '--profile' }
        if ($CreditSupport) { $arguments += '--credit-support' }
        & "$env:JAVA_HOME/bin/java.exe" @arguments
    }
}
if ($LASTEXITCODE -ne 0) { throw "Desktop action failed: $Action (exit $LASTEXITCODE)" }
