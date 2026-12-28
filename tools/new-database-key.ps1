param([Parameter(Mandatory=$true)][string]$KeyFile)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$keyPath=[IO.Path]::GetFullPath($KeyFile)
if(Test-Path -LiteralPath $keyPath){throw 'Key file already exists; nothing changed.'}
if(-not $env:JAVA_HOME -or -not(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){
 $env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent
}
$repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
& mvn -B -ntp -f (Join-Path $root 'backend/pom.xml') $repo '-DskipTests' compile
if($LASTEXITCODE -ne 0){throw 'Could not compile key provisioning tool'}
& java -cp (Join-Path $root 'backend/target/classes') vn.transport.backend.security.storage.DatabaseKeyTool create $keyPath
if($LASTEXITCODE -ne 0){throw 'Key provisioning failed; existing keys were preserved'}
