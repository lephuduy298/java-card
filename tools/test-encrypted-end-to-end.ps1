param([switch]$SkipWebSmoke)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$statePath=Join-Path $root '.local/plan54/mysql/state.json'
if(-not(Test-Path -LiteralPath $statePath)){throw 'Prepare the isolated encrypted test server first.'}
$state=Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
if($state.port -ne 3311){throw 'Unexpected test server'}
$env:CRYPTO_DB_URL='jdbc:mysql://127.0.0.1:3311/transport_crypto_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:CRYPTO_DB_USERNAME='crypto_app'
$env:CRYPTO_DB_PASSWORD=$state.appPassword
if(-not $env:JAVA_HOME -or -not(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){$env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent}
Push-Location $root
try {
 if(-not $SkipWebSmoke){
  & ./tools/web.ps1 build
  if($LASTEXITCODE -ne 0){throw 'Web build failed before encrypted UI checks'}
 }
 $repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
 foreach($module in @('backend','desktop-app')){
  $dependencyFile=Join-Path $root ($module+'/target/customer-test-classpath.txt')
  & mvn -B -ntp -f ($module+'/pom.xml') $repo '-DskipTests' compile dependency:build-classpath ('-Dmdep.outputFile='+$dependencyFile) '-DincludeScope=runtime'
  if($LASTEXITCODE -ne 0){throw "Could not build $module customer harness dependencies"}
 }
 $desktopDeps=(Get-Content desktop-app/target/customer-test-classpath.txt -Raw).Trim()
 $backendDeps=(Get-Content backend/target/customer-test-classpath.txt -Raw).Trim()
 $classes=Join-Path $root 'integration-tests/target/encrypted-customer-classes'
 New-Item -ItemType Directory -Force $classes | Out-Null
 $classpath=(Join-Path $root 'backend/target/classes')+';'+(Join-Path $root 'desktop-app/target/classes')+';'+$classes+';'+$backendDeps+';'+$desktopDeps
 $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java'|ForEach-Object FullName)
 & javac -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java integration-tests/IssuanceEndToEnd.java integration-tests/EncryptedCustomerEndToEnd.java
 if($LASTEXITCODE -ne 0){throw 'Customer purchase harness compilation failed'}
 $harnessArguments=@();if(-not $SkipWebSmoke){$harnessArguments=@('--web-smoke')}
 & java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp $classpath EncryptedCustomerEndToEnd @harnessArguments
 if($LASTEXITCODE -ne 0){throw 'Customer purchase end-to-end checks failed'}
}finally{Pop-Location}
