param([string]$KitRoot='C:/JavaCardKit',[ValidateRange(1,10000)][int]$BenchmarkRounds=10000,[switch]$BusinessBudget,[switch]$StorageBudget,[ValidateRange(1,30000)][int]$StorageRounds=10000,[switch]$KeyStoreTest,[switch]$FinancialDemo)
$ErrorActionPreference='Stop'
if($FinancialDemo){$KeyStoreTest=$true}
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root '.local/plan54/native-jcvm'
$simulator=Join-Path $KitRoot 'SDK/Tools/JCIDE/simulators/jcvm_Default.exe'
$gp=Join-Path $private 'gp.jar'
$ports=@(19025,19026,19035,19550,19551)
if(-not(Test-Path -LiteralPath $simulator)){throw 'Native JCIDE simulator not found'}
if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -in $ports }){throw 'Native test ports are occupied; no existing process was changed'}
New-Item -ItemType Directory -Force $private | Out-Null
if(-not(Test-Path -LiteralPath $gp)){
 Invoke-WebRequest -Uri 'https://github.com/martinpaljak/GlobalPlatformPro/releases/download/v25.10.20/gp.jar' -OutFile $gp
}
if((Get-FileHash -LiteralPath $gp -Algorithm SHA256).Hash.ToLowerInvariant() -ne 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122'){throw 'Official GP release checksum mismatch'}
Push-Location $root
$nativeProcess=$null
try{
 & ./tools/test-storage-crypto.ps1 build -KitRoot $KitRoot
 if($LASTEXITCODE -ne 0){throw 'Diagnostic CAP build failed'}
 & javac -encoding UTF-8 -cp $gp -d $private integration-tests/NativeJcvmT0.java integration-tests/StorageCryptoPcscProbe.java integration-tests/NativeStorageCryptoProbe.java integration-tests/CardReaderInventory.java integration-tests/NativeAppletBudgetProbe.java
 if($LASTEXITCODE -ne 0){throw 'Native test runner compilation failed'}
 $nativeProcess=Start-Process -FilePath $simulator -ArgumentList @('-pa','19025','-preader','19026','-pcl','19035','-pdb','19551','-pde','19550') -WorkingDirectory $private -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $private 'simulator.stdout') -RedirectStandardError (Join-Path $private 'simulator.stderr')
 @{pid=$nativeProcess.Id;started=$nativeProcess.StartTime.ToUniversalTime().ToString('o');executable=$simulator;port=19025} | ConvertTo-Json | Set-Content (Join-Path $private 'owned-process.json')
 $ready=$false
 for($attempt=0;$attempt -lt 25;$attempt++){
  if(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -eq 19025 -and $_.OwningProcess -eq $nativeProcess.Id }){$ready=$true;break}
  if($nativeProcess.HasExited){throw 'Native simulator exited before listening'}
  Start-Sleep -Milliseconds 200
 }
 if(-not $ready){throw 'Native simulator did not expose owned APDU port'}
 & java '-Dorg.slf4j.simpleLogger.defaultLogLevel=warn' -cp "$private;$gp" NativeStorageCryptoProbe --owned-test-vm $BenchmarkRounds 2>&1 | Tee-Object -FilePath (Join-Path $private 'native-result.txt')
 if($LASTEXITCODE -ne 0){throw 'Native M0 checks failed; inspect native-result.txt'}
 if($KeyStoreTest -and $StorageBudget){throw 'Use separate VMs for P1 and P2 budgets'}
 if($BusinessBudget -or $StorageBudget -or $KeyStoreTest){
  $source=[IO.File]::ReadAllText((Join-Path $root 'card-applet/src/main/java/vn/transport/card/TransportApplet.java'))
  $source=$source.Replace('ins!=0x1D&&','ins!=0x1D&&ins!=0x1E&&')
  $instrument='if(ins==0x1E){putShort(b,(short)0,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT));putShort(b,(short)2,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_TRANSIENT_RESET));putShort(b,(short)4,JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_PERSISTENT));putShort(b,(short)6,JCSystem.getUnusedCommitCapacity());apdu.setOutgoingAndSend((short)0,(short)8);return;}'
  $source=$source.Replace('if(ins==0x10) {',$instrument+'if(ins==0x10) {')
  $keySource=[IO.File]::ReadAllText((Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardKeyStore.java'))
  $financialSource=[IO.File]::ReadAllText((Join-Path $root 'card-applet/src/main/java/vn/transport/card/CardFinancialStore.java'))
  if($KeyStoreTest){
   $source=$source.Replace('ins!=0x1E&&','ins!=0x1E&&ins!=0x2F&&')
   $source=$source.Replace('private final OwnerPIN pin;','private final OwnerPIN pin; private boolean storageFault;')
   $source=$source.Replace('JCSystem.commitTransaction();','if(storageFault)ISOException.throwIt((short)0x6581);JCSystem.commitTransaction();')
   $source=$source.Replace('catch(ISOException e) { if(storageKeys!=null&&','catch(ISOException e) { storageFault=false;if(storageKeys!=null&&')
   $debug='if(ins==0x2F){if(length<1)ISOException.throwIt((short)0x6700);if(incoming[0]==6){storageFault=true;return;}if(incoming[0]>=20){byte[] slot=incoming[0]==20?profileData():incoming[0]==21?(photoBank==0?photo0:photo1):incoming[0]==22?(photoBank==0?photo1:photo0):(photoBank==0?photoManifest0:photoManifest1);if(incoming[0]==24){slot=incoming[1]==0?profileData():incoming[1]==1?(photoBank==0?photo0:photo1):incoming[1]==2?(photoBank==0?photo1:photo0):(photoBank==0?photoManifest0:photoManifest1);slot[Util.getShort(incoming,(short)2)]^=1;return;}short at=Util.getShort(incoming,(short)1),size=(short)(incoming[3]&255);if(size>128||at<0||(short)(at+size)>slot.length)ISOException.throwIt((short)0x6A80);Util.arrayCopyNonAtomic(slot,at,b,(short)0,size);apdu.setOutgoingAndSend((short)0,size);return;}if(storageKeys==null)ISOException.throwIt((short)0x6985);short reply=storageKeys.diagnostic(b);apdu.setOutgoingAndSend((short)0,reply);return;}'
   $source=$source.Replace('if(secureMaintenance){',$debug+'if(secureMaintenance){')
   $source=$source.Replace('if(incoming[0]>=20){','if(incoming[0]==30||incoming[0]==31){short reply=finances.diagnostic(incoming,b);apdu.setOutgoingAndSend((short)0,reply);return;}if(incoming[0]>=20){')
   $financialDebug='short diagnostic(byte[] input,byte[] out){byte type=input[1];byte[] data=bank(type,false);short at=Util.getShort(input,(short)2);if(input[0]==31){data[at]^=1;return 0;}short size=(short)(input[4]&255);if(at<0||size>128||(short)(at+size)>data.length)ISOException.throwIt((short)0x6A80);Util.arrayCopyNonAtomic(data,at,out,(short)0,size);return size;}'
   $financialSource=$financialSource.Replace('private short index(byte type){',$financialDebug+'private short index(byte type){')
   $keyDebug='short diagnostic(byte[] out){byte action=input[0];if(action==1||action==2||action==8){Util.arrayCopyNonAtomic(action==1?selected():action==2?system:inactive(),(short)0,out,(short)0,(short)112);return 112;}if(action==3){require(unlocked());enc.getKey(input,(short)0);tag.getKey(input,(short)16);sha.doFinal(input,(short)0,(short)32,out,(short)0);return 32;}if(action==4||action==5){short at=(short)(input[1]&255);require(at<112);(action==4?selected():system)[at]^=1;return 0;}if(action==7){out[0]=unlocked()?(byte)1:(byte)0;out[1]=(byte)(generation>>8);out[2]=(byte)generation;out[3]=active;return 4;}ISOException.throwIt((short)0x6A86);return 0;}'
   $keySource=$keySource.Replace('private byte[] selected(){',$keyDebug+'private byte[] selected(){')
  }
  if($StorageBudget){
   $source=$source.Replace('ins!=0x1E&&','ins!=0x1E&&ins!=0x1F&&')
   $source=$source.Replace('private final OwnerPIN pin;','private final OwnerPIN pin; private CardStorageBudget storageBudget;')
   # Instrument only the ignored CAP copy; preserve every non-borrowed live byte buffer.
   $protected=@('maintenanceAuth','maintenanceProof','maintenanceNonce','creditChallenge','creditWork','travelStaging','bookingsStaging','counterTravelStaging','requestedStartStaging','pricingStaging','walletStaging','maintenanceDomain','uploadId')
   $before=($protected | ForEach-Object { 'Util.arrayFillNonAtomic('+$_+', (short)0,(short)'+$_+'.length,(byte)0x5A);' }) -join ''
   $after=($protected | ForEach-Object { 'for(short check=0;check<'+$_+'.length;check++)if('+$_+'[check]!=(byte)0x5A)ISOException.throwIt((short)0x6F04);' }) -join ''
   $wipeChecks='for(short check=0;check<incoming.length;check++)if(incoming[check]!=0)ISOException.throwIt((short)0x6F05);for(short check=0;check<creditMacWork.length;check++)if(creditMacWork[check]!=0)ISOException.throwIt((short)0x6F05);'
   $storage='if(ins==0x1F){if(storageBudget==null)storageBudget=new CardStorageBudget(incoming,creditWork,creditMacWork,creditCipher,pin,(short)'+$StorageRounds+');'+$before+'short reply=storageBudget.run(apdu,length);'+$after+$wipeChecks+'apdu.setOutgoingAndSend((short)0,reply);return;}'
   $source=$source.Replace('if(secureMaintenance){',$storage+'if(secureMaintenance){')
  }
  $budgetSource=Join-Path $private 'budget-src/TransportApplet.java'
  $budgetOutput=Join-Path $private 'budget-bin'
  New-Item -ItemType Directory -Force (Split-Path $budgetSource -Parent),$budgetOutput | Out-Null
  [IO.File]::WriteAllText($budgetSource,$source,[Text.Encoding]::ASCII)
  $budgetKeySource=Join-Path $private 'budget-src/CardKeyStore.java'
  [IO.File]::WriteAllText($budgetKeySource,$keySource,[Text.Encoding]::ASCII)
  $budgetFinancialSource=Join-Path $private 'budget-src/CardFinancialStore.java'
  [IO.File]::WriteAllText($budgetFinancialSource,$financialSource,[Text.Encoding]::ASCII)
  $cardKit=Join-Path $KitRoot 'SDK/Tools/JCIDE/lib/java_card_kit/2_2_1'
  $compileSources=@($budgetSource,$budgetKeySource,(Join-Path $root 'card-applet/src/main/java/vn/transport/card/EncryptedRecordStore.java'),$budgetFinancialSource)
  if($StorageBudget){$compileSources+=Join-Path $root 'integration-tests/native/CardStorageBudget.java'}
  & java --limit-modules java.base,java.compiler,java.logging -cp "$KitRoot/JDK/lib/tools.jar" com.sun.tools.javac.Main -proc:none -source 1.3 -target 1.1 -bootclasspath "$KitRoot/JDK/jre/lib/rt.jar" -encoding US-ASCII -g -classpath "$cardKit/lib/api.jar" -d $budgetOutput @compileSources
  if($LASTEXITCODE -ne 0){throw 'Memory test CAP compile failed'}
  & java -cp "$cardKit/lib/converter.jar;$cardKit/lib/offcardverifier.jar" com.sun.javacard.converter.Converter -classdir $budgetOutput -exportpath "$cardKit/export_files/api_export_files" -applet 0xF0:0x54:0x52:0x41:0x4E:0x01:0x01 vn.transport.card.TransportApplet -d $budgetOutput -out CAP -debug vn.transport.card 0xF0:0x54:0x52:0x41:0x4E:0x01 1.0
  if($LASTEXITCODE -ne 0){throw 'Memory test CAP conversion failed'}
  $budgetArgs=@('--owned-test-vm')
  if($StorageBudget){$budgetArgs+='--storage-budget'}
  if($FinancialDemo){$budgetArgs+='--financial-demo'}elseif($KeyStoreTest){$budgetArgs+='--key-store'}
  & java '-Dorg.slf4j.simpleLogger.defaultLogLevel=warn' "-Dplan54.storageRounds=$StorageRounds" -cp "$private;$gp" NativeAppletBudgetProbe @budgetArgs 2>&1 | Tee-Object -FilePath (Join-Path $private 'business-budget.txt')
  if($LASTEXITCODE -ne 0){throw 'Native business memory checks failed'}
 }
}finally{
 if($nativeProcess -and -not $nativeProcess.HasExited){Stop-Process -Id $nativeProcess.Id -Force}
 Pop-Location
}
