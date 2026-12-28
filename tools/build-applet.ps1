param([string]$KitRoot = $env:JAVACARD_KIT_ROOT, [string]$HostJava = (Get-Command java).Source)
$ErrorActionPreference = 'Stop'
if (-not $KitRoot) { throw 'Set JAVACARD_KIT_ROOT or pass -KitRoot (directory containing JDK and SDK).' }
$root = Split-Path $PSScriptRoot -Parent
$toolsJar = Join-Path $KitRoot 'JDK/lib/tools.jar'
$cardKit = Join-Path $KitRoot 'SDK/Tools/JCIDE/lib/java_card_kit/2_2_1'
$output = Join-Path $root 'card-applet/bin'
New-Item -ItemType Directory -Force $output | Out-Null
$protocol = ConvertFrom-StringData (Get-Content (Join-Path $root 'protocol/stage-1.properties') -Raw)
function Convert-Aid([string]$hex) {
    if ($hex -notmatch '^(?:[0-9A-Fa-f]{2}){5,16}$') { throw 'Invalid AID' }
    return (([regex]::Matches($hex, '..') | ForEach-Object { '0x' + $_.Value }) -join ':')
}
$source = Join-Path $root 'card-applet/src/main/java/vn/transport/card/TransportApplet.java'
# JCIDE uses this second source layout. Keep its next build on the same version.
$jcideSource = Join-Path $root 'card-applet/src/vn/transport/card/TransportApplet.java'
if (!(Test-Path -LiteralPath $jcideSource) -or [IO.File]::ReadAllText($source) -cne [IO.File]::ReadAllText($jcideSource)) {
    Copy-Item -LiteralPath $source -Destination $jcideSource
}
# Run the bundled legacy compiler on JDK 21; avoid launching the old 32-bit VM.
$keySource=Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardKeyStore.java'
Copy-Item -LiteralPath $keySource -Destination (Join-Path $root 'card-applet/src/vn/transport/card/CardKeyStore.java')
$recordSource=Join-Path $root 'card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java'
Copy-Item -LiteralPath $recordSource -Destination (Join-Path $root 'card-applet/src/vn/transport/card/EncryptedRecordStore.java')
$financialSource=Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardFinancialStore.java'
Copy-Item -LiteralPath $financialSource -Destination (Join-Path $root 'card-applet/src/vn/transport/card/CardFinancialStore.java')
& $HostJava --limit-modules java.base,java.compiler,java.logging -cp $toolsJar com.sun.tools.javac.Main -proc:none -source 1.3 -target 1.1 -bootclasspath "$KitRoot/JDK/jre/lib/rt.jar" -encoding US-ASCII -g -classpath "$cardKit/lib/api.jar" -d $output $source $keySource $recordSource $financialSource
if ($LASTEXITCODE -ne 0) { throw 'Applet compilation failed' }
& $HostJava -cp "$cardKit/lib/converter.jar;$cardKit/lib/offcardverifier.jar" com.sun.javacard.converter.Converter -classdir $output -exportpath "$cardKit/export_files/api_export_files" -applet (Convert-Aid $protocol['applet.aid']) vn.transport.card.TransportApplet -d $output -out CAP EXP JCA -debug vn.transport.card (Convert-Aid $protocol['package.aid']) 1.0
if ($LASTEXITCODE -ne 0) { throw 'CAP conversion/verification failed' }
Write-Host "CAP: $output/vn/transport/card/javacard/card.cap"
