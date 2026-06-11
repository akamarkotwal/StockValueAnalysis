"""
Layer 5 — FastAPI Model Serving
================================
Exposes trained PyTorch models as REST endpoints.
Spring Boot calls these endpoints via WebClient.

Start server: uvicorn fastapi_server:app --host 0.0.0.0 --port 8000 --reload

Endpoints:
  GET  /health                  — health check
  GET  /predict/{ticker}        — predict from DB feature vector
  POST /predict/vector          — predict from raw feature vector
  GET  /stocks                  — list all stocks with predictions
"""

import os
import json
import logging
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
from sqlalchemy import create_engine, text
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel
from typing import Optional
from sentiment_model import predict as sentiment_predict
from sentiment_scraper import scrape_headlines, TICKER_ALIASES
import uvicorn

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger(__name__)

# ── Config ───────────────────────────────────────────────────
DB_URL     = os.getenv("DATABASE_URL", "postgresql://stockuser:stockpass@localhost:5432/stockanalysis")
MODELS_DIR = os.getenv("MODELS_DIR", "models")
N_FEATURES = 25
DEVICE     = torch.device("cuda" if torch.cuda.is_available() else "cpu")

engine = create_engine(DB_URL)
log.info(f"Using device: {DEVICE}")


# ════════════════════════════════════════════════════════════
# 1. MODEL ARCHITECTURES (same as ann_model.py)
# ════════════════════════════════════════════════════════════

class ValueScoringNet(nn.Module):
    def __init__(self, input_dim=N_FEATURES, dropout=0.3):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(input_dim, 128), nn.LayerNorm(128), nn.ReLU(), nn.Dropout(dropout),
            nn.Linear(128, 64),        nn.LayerNorm(64),  nn.ReLU(), nn.Dropout(dropout),
            nn.Linear(64, 32),         nn.LayerNorm(32),  nn.ReLU(),
            nn.Linear(32, 1),          nn.Sigmoid()
        )
    def forward(self, x):
        return self.net(x).squeeze(-1) * 100.0


class ValuationClassifier(nn.Module):
    def __init__(self, input_dim=N_FEATURES, dropout=0.3):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(input_dim, 64), nn.LayerNorm(64), nn.ReLU(), nn.Dropout(dropout),
            nn.Linear(64, 32),        nn.ReLU(),         nn.Dropout(dropout),
            nn.Linear(32, 16),        nn.ReLU(),
            nn.Linear(16, 3)
        )
    def forward(self, x):
        return self.net(x)


class DirectionNet(nn.Module):
    def __init__(self, input_dim=N_FEATURES, hidden_dim=64, num_layers=2, dropout=0.3):
        super().__init__()
        self.lstm = nn.LSTM(
            input_size=input_dim, hidden_size=hidden_dim,
            num_layers=num_layers, batch_first=True,
            dropout=dropout if num_layers > 1 else 0.0
        )
        self.classifier = nn.Sequential(
            nn.Linear(hidden_dim, 32), nn.ReLU(), nn.Dropout(dropout), nn.Linear(32, 3)
        )
    def forward(self, x):
        _, (h_n, _) = self.lstm(x)
        return self.classifier(h_n[-1])


# ════════════════════════════════════════════════════════════
# 2. LOAD MODELS AT STARTUP
# ════════════════════════════════════════════════════════════

CLASS_LABELS     = ["undervalued", "fairly_valued", "overvalued"]
DIRECTION_LABELS = ["UP", "NEUTRAL", "DOWN"]

# Global model references — loaded once at startup
_models = {}


def load_all_models():
    """Load all 3 trained models into memory."""
    global _models

    value_net = ValueScoringNet().to(DEVICE)
    value_net.load_state_dict(
        torch.load(f"{MODELS_DIR}/value_scoring_net.pt", map_location=DEVICE))
    value_net.eval()

    classifier = ValuationClassifier().to(DEVICE)
    classifier.load_state_dict(
        torch.load(f"{MODELS_DIR}/valuation_classifier.pt", map_location=DEVICE))
    classifier.eval()

    direction_net = DirectionNet().to(DEVICE)
    direction_net.load_state_dict(
        torch.load(f"{MODELS_DIR}/direction_net.pt", map_location=DEVICE))
    direction_net.eval()

    _models = {
        "value_net":    value_net,
        "classifier":   classifier,
        "direction_net": direction_net,
    }
    log.info("All 3 models loaded successfully")


# ════════════════════════════════════════════════════════════
# 3. PREDICTION LOGIC
# ════════════════════════════════════════════════════════════

def run_prediction(feature_vector: np.ndarray) -> dict:
    """Run all 3 models on a feature vector."""
    x     = torch.tensor(feature_vector, dtype=torch.float32).unsqueeze(0).to(DEVICE)
    x_seq = x.unsqueeze(1)

    with torch.no_grad():
        score        = float(_models["value_net"](x).item())
        class_logits = _models["classifier"](x)
        class_probs  = F.softmax(class_logits, dim=1).squeeze().tolist()
        class_idx    = int(class_logits.argmax(dim=1).item())
        dir_logits   = _models["direction_net"](x_seq)
        dir_probs    = F.softmax(dir_logits, dim=1).squeeze().tolist()
        dir_idx      = int(dir_logits.argmax(dim=1).item())

    return {
        "value_score": round(score, 2),
        "valuation": {
            "label":      CLASS_LABELS[class_idx],
            "confidence": round(max(class_probs), 4),
            "probabilities": {
                "undervalued":   round(class_probs[0], 4),
                "fairly_valued": round(class_probs[1], 4),
                "overvalued":    round(class_probs[2], 4),
            }
        },
        "direction": {
            "label":      DIRECTION_LABELS[dir_idx],
            "confidence": round(max(dir_probs), 4),
            "probabilities": {
                "UP":      round(dir_probs[0], 4),
                "NEUTRAL": round(dir_probs[1], 4),
                "DOWN":    round(dir_probs[2], 4),
            }
        }
    }


def get_feature_vector_from_db(ticker: str) -> np.ndarray:
    """Fetch latest feature vector for a ticker from DB."""
    with engine.connect() as conn:
        row = conn.execute(text("""
            SELECT a.features
            FROM ann_feature_vectors a
            JOIN stocks s ON s.id = a.stock_id
            WHERE s.ticker = :t AND a.feature_version = 'v1'
            ORDER BY a.as_of_date DESC
            LIMIT 1
        """), {"t": ticker.upper()}).fetchone()

    if not row:
        raise HTTPException(
            status_code=404,
            detail=f"No feature vector found for {ticker}. Run feature_pipeline.py first."
        )

    features = json.loads(row[0]) if isinstance(row[0], str) else row[0]
    return np.array(features, dtype=np.float32)


# ════════════════════════════════════════════════════════════
# 4. FASTAPI APP
# ════════════════════════════════════════════════════════════

app = FastAPI(
    title       = "Stock Value Analysis API",
    description = "ANN-based stock value analysis for Indian markets (NSE/BSE)",
    version     = "1.0.0"
)

# Allow Spring Boot to call this API
app.add_middleware(
    CORSMiddleware,
    allow_origins  = ["*"],
    allow_methods  = ["*"],
    allow_headers  = ["*"],
)


@app.on_event("startup")
async def startup_event():
    """Load models when FastAPI starts."""
    log.info("FastAPI starting — loading models...")
    load_all_models()
    log.info("FastAPI ready!")


# ── Pydantic request/response models ────────────────────────

class VectorPredictRequest(BaseModel):
    ticker:  str
    features: list[float]


class PredictionResponse(BaseModel):
    ticker:      str
    value_score: float
    valuation:   dict
    direction:   dict
    status:      str = "success"


# ════════════════════════════════════════════════════════════
# 5. ENDPOINTS
# ════════════════════════════════════════════════════════════

@app.get("/health")
def health_check():
    """
    Health check endpoint.
    Spring Boot pings this before making predictions.
    """
    models_loaded = len(_models) == 3
    return {
        "status":        "UP" if models_loaded else "DOWN",
        "models_loaded": models_loaded,
        "device":        str(DEVICE),
        "model_files": {
            "value_scoring_net":   os.path.exists(f"{MODELS_DIR}/value_scoring_net.pt"),
            "valuation_classifier": os.path.exists(f"{MODELS_DIR}/valuation_classifier.pt"),
            "direction_net":       os.path.exists(f"{MODELS_DIR}/direction_net.pt"),
        }
    }


@app.get("/predict/{ticker}", response_model=PredictionResponse)
def predict_ticker(ticker: str):
    """
    Predict stock value for a ticker.
    Loads feature vector from database automatically.

    Called by Spring Boot:
    GET http://localhost:8000/predict/RELIANCE
    """
    log.info(f"Prediction request for {ticker}")

    if not _models:
        raise HTTPException(status_code=503, detail="Models not loaded yet")

    vector = get_feature_vector_from_db(ticker.upper())
    result = run_prediction(vector)

    return PredictionResponse(
        ticker      = ticker.upper(),
        value_score = result["value_score"],
        valuation   = result["valuation"],
        direction   = result["direction"],
    )


@app.post("/predict/vector", response_model=PredictionResponse)
def predict_from_vector(request: VectorPredictRequest):
    """
    Predict from a raw feature vector (25 floats).
    Used when Spring Boot sends fresh features without storing to DB first.
    """
    if not _models:
        raise HTTPException(status_code=503, detail="Models not loaded yet")

    if len(request.features) != N_FEATURES:
        raise HTTPException(
            status_code=400,
            detail=f"Expected {N_FEATURES} features, got {len(request.features)}"
        )

    vector = np.array(request.features, dtype=np.float32)
    result = run_prediction(vector)

    return PredictionResponse(
        ticker      = request.ticker.upper(),
        value_score = result["value_score"],
        valuation   = result["valuation"],
        direction   = result["direction"],
    )


@app.get("/stocks")
def get_all_predictions():
    """
    Get predictions for all active stocks.
    Returns a ranked list by value_score (highest first).
    """
    if not _models:
        raise HTTPException(status_code=503, detail="Models not loaded yet")

    with engine.connect() as conn:
        rows = conn.execute(text("""
            SELECT s.ticker, s.company_name, s.sector, a.features
            FROM ann_feature_vectors a
            JOIN stocks s ON s.id = a.stock_id
            WHERE a.feature_version = 'v1'
            ORDER BY s.ticker
        """)).fetchall()

    if not rows:
        return {"stocks": [], "count": 0}

    results = []
    for row in rows:
        ticker       = row[0]
        company_name = row[1]
        sector       = row[2]
        features     = json.loads(row[3]) if isinstance(row[3], str) else row[3]
        vector       = np.array(features, dtype=np.float32)

        try:
            result = run_prediction(vector)
            results.append({
                "ticker":       ticker,
                "company_name": company_name,
                "sector":       sector,
                "value_score":  result["value_score"],
                "valuation":    result["valuation"]["label"],
                "direction":    result["direction"]["label"],
                "details":      result,
            })
        except Exception as e:
            log.error(f"Prediction failed for {ticker}: {e}")

    # Sort by value_score descending
    results.sort(key=lambda x: x["value_score"], reverse=True)

    return {
        "stocks": results,
        "count":  len(results),
        "top_pick": results[0]["ticker"] if results else None
    }


@app.get("/")
def root():
    return {
        "message": "Stock Value Analysis API",
        "version": "1.0.0",
        "docs":    "http://localhost:8000/docs",
        "endpoints": {
            "health":         "GET  /health",
            "predict_ticker": "GET  /predict/{ticker}",
            "predict_vector": "POST /predict/vector",
            "all_stocks":     "GET  /stocks",
        }
    }

@app.get("/sentiment/{ticker}")
def get_sentiment(ticker: str, max_headlines: int = 10):
    """Get sentiment analysis for a ticker using latest news headlines."""
    ticker = ticker.upper()
    
    # Get aliases for this ticker
    aliases = TICKER_ALIASES.get(ticker, [ticker])
    
    # Scrape fresh headlines
    raw = scrape_headlines(ticker, aliases=aliases, max_per_feed=30)
    
    if not raw:
        return {
            "ticker": ticker,
            "sentiment_score": 0.0,
            "overall_sentiment": "neutral",
            "confidence": 0.0,
            "headlines_analysed": 0,
            "headlines": []
        }
    
    # Take top N headlines
    headlines = [h["headline"] for h in raw[:max_headlines]]
    
    # Run sentiment model
    results = sentiment_predict(headlines)
    
    # Aggregate: weighted average score (bullish=+1, neutral=0, bearish=-1)
    score_map = {"bullish": 1.0, "bearish": -1.0, "neutral": 0.0}
    scores = [score_map[r["sentiment"]] * r["confidence"] for r in results]
    avg_score = sum(scores) / len(scores)  # -1.0 to +1.0
    
    # Normalize to 0–100
    normalized = round((avg_score + 1) / 2 * 100, 1)
    
    # Overall label
    if avg_score > 0.1:
        overall = "bullish"
    elif avg_score < -0.1:
        overall = "bearish"
    else:
        overall = "neutral"
    
    return {
        "ticker": ticker,
        "sentiment_score": normalized,       # 0–100 (50 = neutral)
        "overall_sentiment": overall,
        "confidence": round(abs(avg_score), 4),
        "headlines_analysed": len(results),
        "headlines": [
            {
                "headline": r["headline"],
                "sentiment": r["sentiment"],
                "confidence": r["confidence"]
            }
            for r in results
        ]
    }

# ════════════════════════════════════════════════════════════
# 6. RUN
# ════════════════════════════════════════════════════════════

if __name__ == "__main__":
    uvicorn.run(
        "fastapi_server:app",
        host    = "0.0.0.0",
        port    = 8000,
        reload  = True,
        log_level = "info"
    )
