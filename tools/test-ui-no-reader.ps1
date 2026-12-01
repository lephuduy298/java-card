$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $fx = @('base','graphics','controls') | ForEach-Object {
        (Resolve-Path ".m2/org/openjfx/javafx-$_/21.0.2/javafx-$_-21.0.2-win.jar").Path
    }
    $fxPath = $fx -join ';'
    New-Item -ItemType Directory -Force integration-tests/target/classes | Out-Null
    & javac --module-path $fxPath --add-modules javafx.controls -cp desktop-app/target/classes -d integration-tests/target/classes integration-tests/UiSmoke.java
    if ($LASTEXITCODE -ne 0) { throw 'UI smoke compilation failed' }
    & java "-Djavafx.cachedir=$root/integration-tests/target/javafx-cache" --module-path $fxPath --add-modules javafx.controls -cp 'desktop-app/target/classes;integration-tests/target/classes' UiSmoke
    if ($LASTEXITCODE -ne 0) { throw 'UI smoke failed (requires no PC/SC reader)' }
} finally { Pop-Location }
