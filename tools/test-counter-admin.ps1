$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
 $dependencies=(Get-Content desktop-app/target/issuance-classpath.txt -Raw).Trim()
 $classes=Join-Path $root 'integration-tests/target/counter-admin-classes'
 New-Item -ItemType Directory -Force $classes | Out-Null
 $classpath=(Join-Path $root 'desktop-app/target/classes')+';'+$classes+';'+$dependencies
 $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java'|ForEach-Object FullName)
 & javac -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java backend/src/main/java/vn/transport/backend/wallet/AesCmac.java integration-tests/IssuanceEndToEnd.java integration-tests/CounterAdminEndToEnd.java integration-tests/CounterPassEndToEnd.java integration-tests/PhoneAccountEndToEnd.java
 if($LASTEXITCODE -ne 0){throw 'Counter administration harness compilation failed'}
 & java -cp $classpath CounterAdminEndToEnd
 if($LASTEXITCODE -ne 0){throw 'Counter administration integration checks failed'}
 & java -cp $classpath CounterPassEndToEnd
 if($LASTEXITCODE -ne 0){throw 'Counter pass integration checks failed'}
 & java -cp $classpath PhoneAccountEndToEnd
 if($LASTEXITCODE -ne 0){throw 'Phone account integration checks failed'}
} finally {Pop-Location}
