param(
    [ValidateSet('build','test','install','run')][string]$Action='build',
    [string]$Device='',
    [switch]$ReverseBackend
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$project=Join-Path $root 'android-app'
if(-not $env:JAVA_HOME -or -not(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))){
    $env:JAVA_HOME=Split-Path (Split-Path (Get-Command javac -ErrorAction Stop).Source -Parent) -Parent
}
$sdk=$env:ANDROID_HOME
if(-not $sdk){$sdk=$env:ANDROID_SDK_ROOT}
if(-not $sdk){
    $properties=Join-Path $project 'local.properties'
    if(Test-Path -LiteralPath $properties){
        $line=Get-Content -LiteralPath $properties | Where-Object {$_ -match '^sdk.dir='} | Select-Object -First 1
        if($line){$sdk=$line.Substring(8).Replace('\:',':').Replace('\\','\')}
    }
}
Push-Location $project
try {
    switch($Action){
        'build' { & ./gradlew.bat :app:assembleDebug }
        'test' { & ./gradlew.bat :app:testDebugUnitTest :app:lintDebug }
        default { & ./gradlew.bat :app:assembleDebug }
    }
    if($LASTEXITCODE -ne 0){throw "Android $Action failed."}
    $apk=Join-Path $project 'app/build/outputs/apk/debug/app-debug.apk'
    if($Action -in @('install','run')){
        if(-not $sdk){throw 'Set ANDROID_HOME or android-app/local.properties to your Android SDK.'}
        $adb=Join-Path $sdk 'platform-tools/adb.exe'
        if(-not(Test-Path -LiteralPath $adb)){throw 'Android platform-tools/adb.exe was not found.'}
        $deviceArguments=@();if($Device){$deviceArguments=@('-s',$Device)}
        & $adb @deviceArguments install -r $apk
        if($LASTEXITCODE -ne 0){throw 'APK installation failed. Check adb devices and device authorization.'}
        if($ReverseBackend){
            & $adb @deviceArguments reverse tcp:8080 tcp:8080
            if($LASTEXITCODE -ne 0){throw 'ADB backend forwarding failed.'}
            Write-Output 'On the login screen, choose Kết nối máy chủ and enter http://127.0.0.1:8080/.'
        }
        if($Action -eq 'run'){
            & $adb @deviceArguments shell am start -n vn.transport.mobile/.MainActivity
            if($LASTEXITCODE -ne 0){throw 'Android app could not be launched.'}
        }
    }
    if(Test-Path -LiteralPath $apk){Write-Output "APK: $apk"}
}finally{Pop-Location}
