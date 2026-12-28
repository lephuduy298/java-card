param([string]$Tests='EncryptedMysqlIntegrationTest,StoredFieldsTest,EncryptedPhotoStoreTest,DatabaseCipherTest,DatabaseKeyRingTest,StorageConfigurationTest')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$statePath=Join-Path $root '.local/plan54/mysql/state.json'
if(-not(Test-Path -LiteralPath $statePath)){throw 'Run tools/prepare-encrypted-demo.ps1 first; no existing database will be used.'}
$state=Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
if($state.port -ne 3311){throw 'Unexpected encrypted-test server port'}
$env:CRYPTO_DB_URL='jdbc:mysql://127.0.0.1:3311/transport_crypto_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'
$env:CRYPTO_DB_USERNAME='crypto_app'
$env:CRYPTO_DB_PASSWORD=$state.appPassword
if(-not $env:JAVA_HOME -or -not(Test-Path "$env:JAVA_HOME/bin/javac.exe")){$env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac).Source -Parent) -Parent}
$testTemp=Join-Path $root 'backend/target/database-crypto-test-temp'
New-Item -ItemType Directory -Force $testTemp | Out-Null
$mockitoAgent=Join-Path $root '.m2/org/mockito/mockito-core/5.17.0/mockito-core-5.17.0.jar'
if(-not(Test-Path -LiteralPath $mockitoAgent)){throw 'Resolve backend test dependencies before running encrypted checks.'}
$jvmArgs='-Djava.io.tmpdir="'+$testTemp+'" -javaagent:"'+$mockitoAgent+'"'
$repo='-Dmaven.repo.local='+(Join-Path $root '.m2')
& mvn -B -ntp -f (Join-Path $root 'backend/pom.xml') $repo "-DargLine=$jvmArgs" "-Dtest=$Tests" test
if($LASTEXITCODE -ne 0){throw 'Encrypted MySQL checks failed; inspect test reports.'}
