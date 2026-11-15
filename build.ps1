$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
Write-Host ''
Write-Host '  FlowEngine build' -ForegroundColor Cyan
Write-Host '  ----------------' -ForegroundColor DarkCyan

Push-Location (Join-Path $root 'frontend')
try {
    if (-not (Test-Path 'node_modules')) {
        Write-Host '  Installing frontend dependencies...' -ForegroundColor Yellow
        npm.cmd install --no-fund --no-audit
    }
    Write-Host '  Building React editor...' -ForegroundColor Yellow
    npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed' }
}
finally {
    Pop-Location
}

Push-Location (Join-Path $root 'backend')
try {
    Write-Host '  Packaging Spring Boot runtime...' -ForegroundColor Yellow
    & .\mvnw.cmd -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw 'Backend build failed' }
}
finally {
    Pop-Location
}

$jar = Join-Path $root 'backend\target\flowengine-1.0.0.jar'
if (-not (Test-Path $jar)) { throw "JAR not found: $jar" }

Write-Host ''
Write-Host '  Build complete.' -ForegroundColor Green
Write-Host "  JAR: $jar" -ForegroundColor Gray
Write-Host '  Start with: .\start.ps1' -ForegroundColor Gray
Write-Host ''
