param(
 [ValidateSet('source','build','probe')][string]$Action='source',
 [string]$KitRoot=$env:JAVACARD_KIT_ROOT,
 [int]$Reader=0,
 [ValidateRange(1,10000)][int]$BenchmarkRounds=100,
 [switch]$TestCard
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$probeRoot=Join-Path $root 'card-crypto-probe'
$probeSources=@(Get-ChildItem (Join-Path $probeRoot 'src') -Recurse -Filter '*.java' | ForEach-Object FullName)
if($Action -eq 'build'){
 if(-not $KitRoot){throw 'Set JAVACARD_KIT_ROOT or pass -KitRoot C:/JavaCardKit.'}
 $cardKit=Join-Path $KitRoot 'SDK/Tools/JCIDE/lib/java_card_kit/2_2_1'
 $toolsJar=Join-Path $KitRoot 'JDK/lib/tools.jar'
 $output=Join-Path $probeRoot 'bin'
 New-Item -ItemType Directory -Force $output | Out-Null
 & java --limit-modules java.base,java.compiler,java.logging -cp $toolsJar com.sun.tools.javac.Main -proc:none -source 1.3 -target 1.1 -bootclasspath "$KitRoot/JDK/jre/lib/rt.jar" -encoding US-ASCII -g -classpath "$cardKit/lib/api.jar" -d $output @probeSources
 if($LASTEXITCODE -ne 0){throw 'Diagnostic applet compilation failed.'}
 & java -cp "$cardKit/lib/converter.jar;$cardKit/lib/offcardverifier.jar" com.sun.javacard.converter.Converter -classdir $output -exportpath "$cardKit/export_files/api_export_files" -applet 0xF0:0x54:0x52:0x41:0x4E:0x7E:0x01:0x01 vn.transport.probe.StorageCryptoProbeApplet -d $output -out CAP EXP JCA -debug vn.transport.probe 0xF0:0x54:0x52:0x41:0x4E:0x7E:0x01 1.0
 if($LASTEXITCODE -ne 0){throw 'Diagnostic CAP conversion/verification failed.'}
 Write-Host "Separate diagnostic CAP: $output/vn/transport/probe/javacard/probe.cap"
 Write-Host 'Nothing was installed into JCIDE or sent to any reader.'
 return
}
$classes=Join-Path $root 'integration-tests/target/storage-crypto-probe'
New-Item -ItemType Directory -Force $classes | Out-Null
if($Action -eq 'source'){
 $fixtures=@(Get-ChildItem (Join-Path $root 'integration-tests/fixtures/javacard') -Recurse -Filter '*.java' | ForEach-Object FullName)
 $fixtures+=@(Get-ChildItem (Join-Path $root 'integration-tests/fixtures/javacardx') -Recurse -Filter '*.java' | ForEach-Object FullName)
 & javac -encoding UTF-8 -d $classes @fixtures @probeSources (Join-Path $root 'integration-tests/StorageCryptoProbeChecks.java')
 if($LASTEXITCODE -ne 0){throw 'M0 source check compilation failed.'}
 & java -cp $classes StorageCryptoProbeChecks
 if($LASTEXITCODE -ne 0){throw 'M0 source checks failed.'}
 return
}
if(-not $TestCard){throw 'Use -TestCard only after opening a separate empty JCIDE session and loading the diagnostic CAP. Keep the transport-card session unchanged.'}
& javac -encoding UTF-8 -d $classes (Join-Path $root 'integration-tests/StorageCryptoPcscProbe.java')
if($LASTEXITCODE -ne 0){throw 'M0 PC/SC runner compilation failed.'}
$reportDir=Join-Path $root '.local/storage-crypto-probe'
New-Item -ItemType Directory -Force $reportDir | Out-Null
& java -cp $classes StorageCryptoPcscProbe "$Reader" --test-card "$BenchmarkRounds" 2>&1 | Tee-Object -FilePath (Join-Path $reportDir 'native-result.txt')
if($LASTEXITCODE -ne 0){throw 'M0 native checks failed; see .local/storage-crypto-probe/native-result.txt.'}
