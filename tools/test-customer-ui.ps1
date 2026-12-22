param([string[]]$Cases = @('ServiceCounterUiSmoke','CounterLoginUiSmoke','DeviceRolesUiSmoke','InputFocusUiSmoke','PinChangeUiSmoke','UnifiedDesktopUiSmoke'))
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
    & javac --module-path $fxPath --add-modules javafx.controls -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java integration-tests/IssuanceEndToEnd.java integration-tests/CustomerUiFixture.java integration-tests/ServiceCounterUiSmoke.java integration-tests/CounterLoginUiSmoke.java integration-tests/DeviceRolesUiSmoke.java integration-tests/InputFocusUiSmoke.java integration-tests/PinChangeUiSmoke.java integration-tests/UnifiedDesktopUiSmoke.java
    if($LASTEXITCODE -ne 0){throw 'Customer JavaFX harness compilation failed.'}
    foreach($case in $Cases){
        if($case -notin @('ServiceCounterUiSmoke','CounterLoginUiSmoke','DeviceRolesUiSmoke','InputFocusUiSmoke','PinChangeUiSmoke','UnifiedDesktopUiSmoke')){throw 'Unknown customer UI smoke case.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath $case
        if($LASTEXITCODE -ne 0){throw "Customer JavaFX harness failed: $case"}
    }
} finally {Pop-Location}
