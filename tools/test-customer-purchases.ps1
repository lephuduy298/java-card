$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
if($env:TEST_DB_URL -notmatch '^jdbc:mysql://127\.0\.0\.1:3308/transport_admin_test\?'){throw 'Configure TEST_DB_URL and TEST_DB_PASSWORD for the dedicated test database on port 3308.'}
if(-not $env:JAVA_HOME -or -not(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){$env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent}
Push-Location $root
try {
 $repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
 foreach($module in @('backend','desktop-app')){
  $dependencyFile=Join-Path $root ($module+'/target/customer-test-classpath.txt')
  & mvn -B -ntp -f ($module+'/pom.xml') $repo '-DskipTests' compile dependency:build-classpath ('-Dmdep.outputFile='+$dependencyFile) '-DincludeScope=runtime'
  if($LASTEXITCODE -ne 0){throw "Could not build $module customer harness dependencies"}
 }
 $desktopDeps=(Get-Content desktop-app/target/customer-test-classpath.txt -Raw).Trim()
 $backendDeps=(Get-Content backend/target/customer-test-classpath.txt -Raw).Trim()
 $classes=Join-Path $root 'integration-tests/target/customer-purchases-classes'
 New-Item -ItemType Directory -Force $classes | Out-Null
 $classpath=(Join-Path $root 'backend/target/classes')+';'+(Join-Path $root 'desktop-app/target/classes')+';'+$classes+';'+$backendDeps+';'+$desktopDeps
 $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java'|ForEach-Object FullName)
 & javac -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java integration-tests/IssuanceEndToEnd.java integration-tests/CustomerPurchasesEndToEnd.java
 if($LASTEXITCODE -ne 0){throw 'Customer purchase harness compilation failed'}
 & java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp $classpath CustomerPurchasesEndToEnd
 if($LASTEXITCODE -ne 0){throw 'Customer purchase end-to-end checks failed'}
}finally{Pop-Location}
