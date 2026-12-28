param([switch]$Ui)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $cpFile=Join-Path $root 'desktop-app/target/issuance-classpath.txt'
    if(-not (Test-Path -LiteralPath $cpFile)) { throw 'Build desktop and generate Maven dependency:build-classpath with mdep.outputFile=target/issuance-classpath.txt first.' }
    $dependencies=(Get-Content -LiteralPath $cpFile -Raw).Trim()
    $mysql=(Resolve-Path '.m2/com/mysql/mysql-connector-j/9.7.0/mysql-connector-j-9.7.0.jar').Path
    $classes=Join-Path $root 'integration-tests/target/e2e-classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $classpath=(Join-Path $root 'desktop-app/target/classes')+';'+$classes+';'+$dependencies+';'+$mysql
    $fixtures=@(Get-ChildItem integration-tests/fixtures -Recurse -Filter '*.java' | ForEach-Object FullName)
    & javac -encoding UTF-8 -cp $classpath -d $classes @fixtures card-applet/src/main/java/vn/transport/card/TransportApplet.java card-applet/src/main/java/vn/transport/card/CardKeyStore.java card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java card-applet/src/main/java/vn/transport/card/CardFinancialStore.java integration-tests/IssuanceEndToEnd.java integration-tests/MaintenanceEndToEnd.java integration-tests/WebWorkEndToEnd.java integration-tests/TopUpEndToEnd.java integration-tests/TravelEndToEnd.java
    if($LASTEXITCODE -ne 0){throw 'Source integration harness compilation failed.'}
    $previousPassword=$env:DB_PASSWORD
    try {
        if(-not $env:DB_PASSWORD){$state=Get-Content .local/local-stack.json -Raw|ConvertFrom-Json;$env:DB_PASSWORD=$state.dbPassword}
        & java -cp $classpath IssuanceEndToEnd http://127.0.0.1:8081
        if($LASTEXITCODE -ne 0){throw 'Issuance integration harness failed. It requires an isolated test backend 8081 with fixture staff/terminal; never point this at the user database.'}
        & java -cp $classpath MaintenanceEndToEnd
        if($LASTEXITCODE -ne 0){throw 'Maintenance integration harness failed.'}
        & java -cp $classpath WebWorkEndToEnd
        if($LASTEXITCODE -ne 0){throw 'Web work integration harness failed.'}
        & java -cp $classpath TopUpEndToEnd
        if($LASTEXITCODE -ne 0){throw 'Top-up integration harness failed.'}
        & java -cp $classpath TravelEndToEnd
        if($LASTEXITCODE -ne 0){throw 'Travel integration harness failed.'}
    } finally {$env:DB_PASSWORD=$previousPassword}
    if($Ui){
        $fx=@('base','graphics','controls')|ForEach-Object{(Resolve-Path ".m2/org/openjfx/javafx-$_/21.0.2/javafx-$_-21.0.2-win.jar").Path}
        $fxPath=$fx -join ';'
        & javac --module-path $fxPath --add-modules javafx.controls -encoding UTF-8 -cp $classpath -d $classes integration-tests/IssuanceUiSmoke.java integration-tests/MaintenanceUiSmoke.java integration-tests/UnifiedDesktopUiSmoke.java integration-tests/InputFocusUiSmoke.java integration-tests/CustomerUiFixture.java integration-tests/ServiceCounterUiSmoke.java integration-tests/PinChangeUiSmoke.java integration-tests/DeviceRolesUiSmoke.java integration-tests/WalletUiSmoke.java integration-tests/TravelUiSmoke.java
        if($LASTEXITCODE -ne 0){throw 'JavaFX issuance harness compilation failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath IssuanceUiSmoke
        if($LASTEXITCODE -ne 0){throw 'JavaFX issuance harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath MaintenanceUiSmoke
        if($LASTEXITCODE -ne 0){throw 'JavaFX maintenance harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath UnifiedDesktopUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Unified desktop harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath InputFocusUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Input focus harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath ServiceCounterUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Service counter touch UI harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath PinChangeUiSmoke
        if($LASTEXITCODE -ne 0){throw 'PIN change UI harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath DeviceRolesUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Device role UI harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath WalletUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Wallet desktop harness failed.'}
        & java '-Djavafx.cachedir=integration-tests/target/javafx-cache' --module-path $fxPath --add-modules javafx.controls -cp $classpath TravelUiSmoke
        if($LASTEXITCODE -ne 0){throw 'Travel desktop harness failed.'}
    }
} finally {Pop-Location}
