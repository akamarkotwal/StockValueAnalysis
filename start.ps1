# ══════════════════════════════════════════════════════════════
# Stock Value Analysis System — Quick Start Script
# Run this instead of opening 4 terminals manually
# Usage: Right-click → Run with PowerShell
# ══════════════════════════════════════════════════════════════

Write-Host "Starting Stock Value Analysis System..." -ForegroundColor Cyan

# Check Docker is running
$docker = Get-Process "Docker Desktop" -ErrorAction SilentlyContinue
if (-not $docker) {
    Write-Host "Starting Docker Desktop..." -ForegroundColor Yellow
    Start-Process "C:\Program Files\Docker\Docker\Docker Desktop.exe"
    Start-Sleep -Seconds 15
}

# Start with Docker Compose
Write-Host "`nStarting all services with Docker Compose..." -ForegroundColor Green
docker-compose -f "C:\Users\91976\Documents\StockValueAnlysis\docker-compose.yml" up -d

# Wait for services
Write-Host "`nWaiting for services to start..." -ForegroundColor Yellow
Start-Sleep -Seconds 20

# Check status
Write-Host "`nService status:" -ForegroundColor Cyan
docker-compose -f "C:\Users\91976\Documents\StockValueAnlysis\docker-compose.yml" ps

Write-Host "`n✅ All services started!" -ForegroundColor Green
Write-Host "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━" -ForegroundColor DarkGray
Write-Host "  Dashboard : http://localhost:5173" -ForegroundColor White
Write-Host "  API       : http://localhost:8080/api/v1" -ForegroundColor White
Write-Host "  ML API    : http://localhost:8000/docs" -ForegroundColor White
Write-Host "  pgAdmin   : http://localhost:5050" -ForegroundColor White
Write-Host "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━" -ForegroundColor DarkGray

# Open dashboard in browser
Start-Sleep -Seconds 5
Start-Process "http://localhost:5173"
