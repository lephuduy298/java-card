$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
if(-not $env:JAVA_HOME -or -not(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){
 $env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent
}
$testTemp=Join-Path $root 'backend/target/database-crypto-test-temp'
New-Item -ItemType Directory -Force $testTemp | Out-Null
$repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
$jvmArgs='-Djava.io.tmpdir="'+$testTemp+'"'
& mvn -B -ntp -f (Join-Path $root 'backend/pom.xml') $repo "-DargLine=$jvmArgs" '-Dtest=DatabaseCipherTest,DatabaseKeyRingTest' test
if($LASTEXITCODE -ne 0){throw 'Database crypto unit checks failed.'}
