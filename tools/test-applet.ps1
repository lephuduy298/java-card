$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$output = Join-Path $root 'integration-tests/target/classes'
New-Item -ItemType Directory -Force $output | Out-Null
$fixtures = @(Get-ChildItem (Join-Path $root 'integration-tests/fixtures') -Recurse -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 -d $output @fixtures (Join-Path $root 'card-applet/src/main/java/vn/transport/card/TransportApplet.java')
if ($LASTEXITCODE -ne 0) { throw 'Applet harness compilation failed' }
& java -cp $output AppletChecks
if ($LASTEXITCODE -ne 0) { throw 'Applet harness checks failed' }

& java -cp $output MaintenanceChecks
if ($LASTEXITCODE -ne 0) { throw 'Maintenance applet checks failed' }

& java -cp $output WalletChecks
if ($LASTEXITCODE -ne 0) { throw 'Wallet applet checks failed' }

& java -cp $output TravelChecks
if ($LASTEXITCODE -ne 0) { throw 'Travel applet checks failed' }

& java -cp $output StationChecks
if ($LASTEXITCODE -ne 0) { throw 'Station applet checks failed' }
