param([ValidateSet('install','run','build','test')][string]$Action = 'run')
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$env:npm_config_cache = Join-Path $root '.npm-cache'
Push-Location (Join-Path $root 'admin-web')
try {
    switch ($Action) {
        'install' { & npm ci }
        'run' { & npm start }
        'build' { & npm run build }
        'test' { & npm run test:e2e }
    }
    if ($LASTEXITCODE -ne 0) { throw "Web action failed: $Action (exit $LASTEXITCODE)" }
} finally { Pop-Location }
