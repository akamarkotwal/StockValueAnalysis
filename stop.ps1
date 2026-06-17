# Stop all services
Write-Host "Stopping all services..." -ForegroundColor Yellow
docker-compose -f "C:\Users\91976\Documents\StockValueAnlysis\docker-compose.yml" down
Write-Host "✅ All services stopped." -ForegroundColor Green
