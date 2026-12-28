$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$config=Get-Content (Join-Path $root 'backend/src/main/resources/application.yml') -Raw
$fixture=Get-Content (Join-Path $root '.local/admin-encrypted-demo/state.json') -Raw | ConvertFrom-Json
$result=Get-Content (Join-Path $root '.local/normal-run/acceptance.json') -Raw | ConvertFrom-Json
if($result.status -ne 'PASS' -or $result.database -ne 'transport_admin'){throw 'Run the owned normal acceptance before browser validation'}
$env:E2E_NORMAL_RUN='1';$env:E2E_BASE_URL='http://127.0.0.1:4200'
$env:E2E_CRYPTO_ADMIN='admin';$env:E2E_CRYPTO_USER='demo_user';$env:E2E_CRYPTO_CARD_CODE=$result.cardCode
$env:E2E_CRYPTO_PASSWORD=[regex]::Match($config,'BOOTSTRAP_ADMIN_PASSWORD:([^}]+)').Groups[1].Value
$env:E2E_CRYPTO_USER_PASSWORD=$fixture.demoPassword
$env:E2E_CRYPTO_TOPUP_TOTAL=[string]$result.report.topUpTotal
$env:E2E_CRYPTO_PASS_TOTAL=[string]$result.report.passFeeTotal
$env:E2E_CRYPTO_TRIP_TOTAL=[string]$result.report.tripFareTotal
$env:E2E_CRYPTO_HISTORY_COUNT='10' # First page, not the total across all history pages.
Push-Location (Join-Path $root 'admin-web')
try{
 & node node_modules/@playwright/test/cli.js test e2e/encrypted-smoke.spec.ts --reporter=list
 if($LASTEXITCODE -ne 0){throw 'Normal browser acceptance failed'}
}finally{Pop-Location}
