param([string]$ReportDirectory='.local/admin-encrypted-demo')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$private=Join-Path $root $ReportDirectory
if(-not(Test-Path -LiteralPath $private -PathType Container)){throw 'Report directory must already exist'}
$configuration=Get-Content (Join-Path $root 'backend/src/main/resources/application.yml') -Raw
$dbUser=if($env:DB_USERNAME){$env:DB_USERNAME}else{[regex]::Match($configuration,'DB_USERNAME:([^}]+)').Groups[1].Value}
$dbPassword=if($env:DB_PASSWORD){$env:DB_PASSWORD}else{[regex]::Match($configuration,'DB_PASSWORD:([^}]+)').Groups[1].Value}
$fields=[ordered]@{}
foreach($line in Get-Content (Join-Path $root 'backend/src/main/java/db/encrypted/V27__EncryptedSchema.java')){
 $match=[regex]::Match($line,'columns\.put\("([a-z_]+)",List\.of\((.*?)\)\)')
 if($match.Success){$fields[$match.Groups[1].Value]=@([regex]::Matches($match.Groups[2].Value,'"([a-z_]+)"') | ForEach-Object {$_.Groups[1].Value})}
}
if($fields.Count -ne 13){throw 'Schema scope changed; review audit field mapping'}
$fields['card_issuances']+=@('card_code_value');$fields['users']+=@('login_value')
$queries=@()
foreach($table in $fields.Keys){foreach($column in $fields[$table]){$queries+="SELECT '$table.$column' AS protected_field,COUNT($column) AS non_null,COALESCE(SUM($column NOT LIKE 'tdb1:%'),0) AS unwrapped FROM $table"}}
foreach($table in @('card_photos','issuance_request_photos','operation_request_photos')){$queries+="SELECT '$table.content' AS protected_field,COUNT(content) AS non_null,COALESCE(SUM(LEFT(content,4)<>X'54444243'),0) AS unwrapped FROM $table"}
$previous=$env:MYSQL_PWD
try{
 $env:MYSQL_PWD=$dbPassword
 $output=& 'C:/Program Files/MySQL/MySQL Server 9.1/bin/mysql.exe' --no-defaults --host=127.0.0.1 --port=3306 ("--user="+$dbUser) --database=transport_admin --batch ('--execute='+($queries -join ' UNION ALL '))
 if($LASTEXITCODE -ne 0){throw 'Database audit query failed'}
 $output | Set-Content (Join-Path $private 'database-audit.txt')
 $rows=$output | ConvertFrom-Csv -Delimiter "`t"
 $violations=@($rows | Where-Object {[long]$_.unwrapped -ne 0})
 if($violations.Count){$violations | Format-Table;throw 'Unwrapped data found in protected columns'}
 Write-Output ('PASS: '+$rows.Count+' protected text/photo fields checked; all non-null values have encrypted envelopes. Empty fields are reported separately, not evidence of exercised flows.')
 $rows | Where-Object {[long]$_.non_null -gt 0} | Format-Table -AutoSize
}finally{$env:MYSQL_PWD=$previous}
