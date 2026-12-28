$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $dependencies=(Get-Content -LiteralPath 'desktop-app/target/issuance-classpath.txt' -Raw).Trim()
    $classes=Join-Path $root 'integration-tests/target/scheduled-pass-classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $classpath=(Join-Path $root 'desktop-app/target/classes')+';'+(Join-Path $root 'backend/target/classes')+';'+$classes+';'+$dependencies
    $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java'|ForEach-Object FullName)
    & javac -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java integration-tests/IssuanceEndToEnd.java integration-tests/ScheduledPassParityChecks.java
    if($LASTEXITCODE -ne 0){throw 'Pass schedule comparison compilation failed.'}
    & java -cp $classpath ScheduledPassParityChecks
    if($LASTEXITCODE -ne 0){throw 'Pass schedule comparison failed.'}
} finally {Pop-Location}
