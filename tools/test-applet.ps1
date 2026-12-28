$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$output = Join-Path $root 'integration-tests/target/classes'
New-Item -ItemType Directory -Force $output | Out-Null
$fixtures = @(Get-ChildItem (Join-Path $root 'integration-tests/fixtures') -Recurse -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 -d $output @fixtures (Join-Path $root 'card-applet/src/main/java/vn/transport/card/TransportApplet.java') (Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardKeyStore.java') (Join-Path $root 'card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java') (Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardFinancialStore.java') (Join-Path $root 'backend/src/main/java/vn/transport/backend/wallet/AesCmac.java')
if ($LASTEXITCODE -ne 0) { throw 'Applet harness compilation failed' }
& java -cp $output AppletChecks
if ($LASTEXITCODE -ne 0) { throw 'Applet harness checks failed' }

& java -cp $output MaintenanceChecks
if ($LASTEXITCODE -ne 0) { throw 'Maintenance applet checks failed' }

& java -cp $output WalletChecks
if ($LASTEXITCODE -ne 0) { throw 'Wallet applet checks failed' }

& java -cp $output TravelChecks
if ($LASTEXITCODE -ne 0) { throw 'Travel applet checks failed' }

& java -cp $output MonthlyPassWalletChecks
if ($LASTEXITCODE -ne 0) { throw 'Monthly wallet pass applet checks failed' }

& java -cp $output ScheduledPassChecks
if ($LASTEXITCODE -ne 0) { throw 'Scheduled pass applet checks failed' }

& java -cp $output CustomPassStartChecks
if ($LASTEXITCODE -ne 0) { throw 'Custom pass start applet checks failed' }

& java -cp $output PricingChecks
if ($LASTEXITCODE -ne 0) { throw 'Pricing applet checks failed' }

& java -cp $output StationChecks
if ($LASTEXITCODE -ne 0) { throw 'Station applet checks failed' }

& java -cp $output T0AliasChecks
if ($LASTEXITCODE -ne 0) { throw 'T=0 alias applet checks failed' }
& java -cp $output CounterCreditChecks
if ($LASTEXITCODE -ne 0) { throw 'Counter authorized credit checks failed' }
& java -cp $output CounterCreditChecks --portable-oaep
if ($LASTEXITCODE -ne 0) { throw 'Portable RSA-OAEP interoperability checks failed' }
& java -cp $output OaepApduWorkspaceChecks
if ($LASTEXITCODE -ne 0) { throw 'Portable RSA-OAEP APDU workspace checks failed' }
& java -cp $output InitializationChecks
if ($LASTEXITCODE -ne 0) { throw 'Blank card initialization checks failed' }
& java -cp $output CounterMaintenanceChecks
if ($LASTEXITCODE -ne 0) { throw 'Counter card administration checks failed' }
& java -cp $output CounterPassChecks
if ($LASTEXITCODE -ne 0) { throw 'Counter-authorized monthly pass checks failed' }

& java -cp $output PhoneAccountChecks
if ($LASTEXITCODE -ne 0) { throw 'Phone account applet checks failed' }
& java -cp $output StorageKeyChecks
if ($LASTEXITCODE -ne 0) { throw 'Storage key/PIN checks failed' }
& java -cp $output EncryptedProfilePhotoChecks
if ($LASTEXITCODE -ne 0) { throw 'Encrypted profile/photo checks failed' }
& java -cp $output EncryptedFinanceChecks
if ($LASTEXITCODE -ne 0) { throw 'Encrypted financial state/receipt checks failed' }
& java -cp $output EncryptedStorageFeatureChecks
if ($LASTEXITCODE -ne 0) { throw 'Encrypted storage feature checks failed' }

& java -cp $output LostCardRestoreChecks
if ($LASTEXITCODE -ne 0) { throw 'Lost-card restoration checks failed' }
