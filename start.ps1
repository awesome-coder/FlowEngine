$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
$jar = Join-Path $root 'backend\target\flowengine-1.0.0.jar'

if (-not (Test-Path $jar)) {
    Write-Host '  JAR not found, running build first...' -ForegroundColor Yellow
    & (Join-Path $root 'build.ps1')
}

$env:FLOWENGINE_DATA_DIR = Join-Path $root 'data'
$env:FLOWENGINE_AUTO_DEPLOY = 'true'

Write-Host ''
Write-Host '  FlowEngine is starting' -ForegroundColor Cyan
Write-Host '  http://localhost:8080' -ForegroundColor Green
Write-Host '  Press Ctrl+C to stop.' -ForegroundColor Gray
Write-Host ''

& java -jar $jar
