param([string[]]$Cases = @('EncryptedStorageUiSmoke','AccountEnrollmentUiSmoke','ServiceCounterUiSmoke','CounterCashUiSmoke','MonthlyPassPaymentUiSmoke','ScheduledPassUiSmoke','AutomaticPassStartUiSmoke','AutoRefreshCounterUiSmoke','PricingUiSmoke','LegacyPricingUiSmoke','MoneyPrivacyUiSmoke','CardOverviewUiSmoke','PcscT0UiSmoke','CustomerSessionUiSmoke','CounterLoginUiSmoke','DeviceRolesUiSmoke','InputFocusUiSmoke','PinChangeUiSmoke','FirstUsePinUiSmoke','FirstUsePinAckLossUiSmoke','FirstUsePinLegacyIssuanceUiSmoke','ResetPinFirstUseUiSmoke','WebDefaultPinSmoke','UnifiedDesktopUiSmoke'))
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $dependencies=(Get-Content -LiteralPath 'desktop-app/target/issuance-classpath.txt' -Raw).Trim()
    $classes=Join-Path $root 'integration-tests/target/customer-ui-classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $classpath=(Join-Path $root 'desktop-app/target/classes')+';'+$classes+';'+$dependencies
    $fxPath=(@('base','graphics','controls')|ForEach-Object{(Resolve-Path ".m2/org/openjfx/javafx-$_/21.0.2/javafx-$_-21.0.2-win.jar").Path}) -join ';'
    $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java'|ForEach-Object FullName)
    & javac --module-path $fxPath --add-modules javafx.controls -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java backend/src/main/java/vn/transport/backend/wallet/AesCmac.java integration-tests/IssuanceEndToEnd.java integration-tests/CustomerUiFixture.java integration-tests/EncryptedStorageUiSmoke.java integration-tests/ServiceCounterUiSmoke.java integration-tests/AccountEnrollmentUiSmoke.java integration-tests/CounterCashUiSmoke.java integration-tests/MonthlyPassPaymentUiSmoke.java integration-tests/CardOverviewUiSmoke.java integration-tests/PcscT0UiSmoke.java integration-tests/CustomerSessionUiSmoke.java integration-tests/CounterLoginUiSmoke.java integration-tests/DeviceRolesUiSmoke.java integration-tests/InputFocusUiSmoke.java integration-tests/PinChangeUiSmoke.java integration-tests/FirstUsePinUiSmoke.java integration-tests/FirstUsePinAckLossUiSmoke.java integration-tests/FirstUsePinLegacyIssuanceUiSmoke.java integration-tests/ResetPinFirstUseUiSmoke.java integration-tests/WebDefaultPinSmoke.java integration-tests/UnifiedDesktopUiSmoke.java
    if($LASTEXITCODE -ne 0){throw 'Customer JavaFX harness compilation failed.'}
    & javac --module-path $fxPath --add-modules javafx.controls -encoding UTF-8 -cp $classpath -d $classes integration-tests/ScheduledPassUiSmoke.java integration-tests/AutomaticPassStartUiSmoke.java integration-tests/PricingUiSmoke.java integration-tests/LegacyPricingUiSmoke.java integration-tests/MoneyPrivacyUiSmoke.java integration-tests/AutoRefreshCounterUiSmoke.java
    if($LASTEXITCODE -ne 0){throw 'Scheduled pass JavaFX harness compilation failed.'}
    foreach($case in $Cases){
        if($case -notin @('EncryptedStorageUiSmoke','AccountEnrollmentUiSmoke','ServiceCounterUiSmoke','CounterCashUiSmoke','MonthlyPassPaymentUiSmoke','ScheduledPassUiSmoke','AutomaticPassStartUiSmoke','AutoRefreshCounterUiSmoke','PricingUiSmoke','LegacyPricingUiSmoke','MoneyPrivacyUiSmoke','CardOverviewUiSmoke','PcscT0UiSmoke','CustomerSessionUiSmoke','CounterLoginUiSmoke','DeviceRolesUiSmoke','InputFocusUiSmoke','PinChangeUiSmoke','FirstUsePinUiSmoke','FirstUsePinAckLossUiSmoke','FirstUsePinLegacyIssuanceUiSmoke','ResetPinFirstUseUiSmoke','WebDefaultPinSmoke','UnifiedDesktopUiSmoke')){throw 'Unknown customer UI smoke case.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath $case
        if($LASTEXITCODE -ne 0){throw "Customer JavaFX harness failed: $case"}
    }
} finally {Pop-Location}
