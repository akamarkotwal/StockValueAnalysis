# StockValue·AI — Indian Stock Market Analysis System

An end-to-end AI-powered stock analysis system for the Indian market (NSE).

## Architecture

| Layer | Technology | Status |
|---|---|---|
| Data Import | Screener.in Excel → Spring Boot | ✅ |
| Database | PostgreSQL + TimescaleDB | ✅ |
| Feature Pipeline | Python, Pandas, scikit-learn | ✅ |
| ANN Models | PyTorch (Value + Valuation + Direction) | ✅ |
| Sentiment Model | FinBERT fine-tuned on Indian stock news | ✅ |
| API | FastAPI + Spring Boot | ✅ |
| Dashboard | React + Vite + Recharts | ✅ |

## Quick Start

### Prerequisites
- Docker Desktop
- Java 21
- Python 3.11
- Node.js 20+

### Start everything
```bash
docker-compose up --build
```

Or manually:
```bash
# Terminal 1
docker start stockdb

# Terminal 2
cd JavaBackend/stock-ingestion-service && mvn spring-boot:run

# Terminal 3
cd PythonML && uvicorn fastapi_server:app --host 0.0.0.0 --port 8000 --reload

# Terminal 4
cd stock-dashboard && npm run dev
```

## Services

| Service | URL |
|---|---|
| React Dashboard | http://localhost:5173 |
| Spring Boot API | http://localhost:8080/api/v1 |
| FastAPI ML | http://localhost:8000 |
| FastAPI Docs | http://localhost:8000/docs |
| pgAdmin | http://localhost:5050 |

## ML Models

- **ValueScoringNet** — scores stocks 0–100
- **ValuationClassifier** — undervalued / fairly valued / overvalued
- **DirectionNet (LSTM)** — UP / NEUTRAL / DOWN
- **Sentiment Model (FinBERT)** — bullish / bearish / neutral from news headlines

## Stocks Tracked

RELIANCE, TCS, HDFCBANK, INFY, WIPRO, ICICIBANK,
HINDUNILVR, BAJFINANCE, ASIANPAINT, MARUTI, SUNPHARMA, BCG

## Developer

Built by [@akamarkotwal](https://github.com/akamarkotwal)
