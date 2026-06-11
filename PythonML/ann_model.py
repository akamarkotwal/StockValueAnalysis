"""
Layer 4 — PyTorch ANN Model
============================
Three models for Indian Stock Value Analysis:
  1. ValueScoringNet    — Feedforward ANN → value score 0-100
  2. ValuationClassifier— Feedforward ANN → undervalued/fairly_valued/overvalued
  3. DirectionNet       — LSTM            → UP / NEUTRAL / DOWN

Run training:   python ann_model.py train
Run prediction: python ann_model.py predict RELIANCE
"""

import os
import sys
import json
import logging
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
from torch.utils.data import Dataset, DataLoader
from sqlalchemy import create_engine, text

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger(__name__)

# ── Config ───────────────────────────────────────────────────
DB_URL     = os.getenv("DATABASE_URL", "postgresql://stockuser:stockpass@localhost:5432/stockanalysis")
MODELS_DIR = "models"
N_FEATURES = 25
DEVICE     = torch.device("cuda" if torch.cuda.is_available() else "cpu")

os.makedirs(MODELS_DIR, exist_ok=True)
engine = create_engine(DB_URL)

log.info(f"Using device: {DEVICE}")


# ════════════════════════════════════════════════════════════
# 1. MODEL ARCHITECTURES
# ════════════════════════════════════════════════════════════

class ValueScoringNet(nn.Module):
    """
    Feedforward ANN using LayerNorm (works with any batch size including 1).
    Input : 25 normalized features
    Output: value score 0-100 (higher = more attractive / undervalued)
    """
    def __init__(self, input_dim=N_FEATURES, dropout=0.3):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(input_dim, 128),
            nn.LayerNorm(128),
            nn.ReLU(),
            nn.Dropout(dropout),

            nn.Linear(128, 64),
            nn.LayerNorm(64),
            nn.ReLU(),
            nn.Dropout(dropout),

            nn.Linear(64, 32),
            nn.LayerNorm(32),
            nn.ReLU(),

            nn.Linear(32, 1),
            nn.Sigmoid()        # output 0-1, multiply by 100
        )

    def forward(self, x):
        return self.net(x).squeeze(-1) * 100.0


class ValuationClassifier(nn.Module):
    """
    Feedforward ANN classifier using LayerNorm.
    Input : 25 normalized features
    Output: 3 classes
        0 = undervalued
        1 = fairly_valued
        2 = overvalued
    """
    def __init__(self, input_dim=N_FEATURES, dropout=0.3):
        super().__init__()
        self.net = nn.Sequential(
            nn.Linear(input_dim, 64),
            nn.LayerNorm(64),
            nn.ReLU(),
            nn.Dropout(dropout),

            nn.Linear(64, 32),
            nn.ReLU(),
            nn.Dropout(dropout),

            nn.Linear(32, 16),
            nn.ReLU(),

            nn.Linear(16, 3)    # 3 classes — no softmax (CrossEntropyLoss handles it)
        )

    def forward(self, x):
        return self.net(x)


class DirectionNet(nn.Module):
    """
    LSTM for sequential feature windows.
    Input : (batch, seq_len, 25)
    Output: 3 classes → 0=UP  1=NEUTRAL  2=DOWN
    """
    def __init__(self, input_dim=N_FEATURES, hidden_dim=64, num_layers=2, dropout=0.3):
        super().__init__()
        self.lstm = nn.LSTM(
            input_size  = input_dim,
            hidden_size = hidden_dim,
            num_layers  = num_layers,
            batch_first = True,
            dropout     = dropout if num_layers > 1 else 0.0
        )
        self.classifier = nn.Sequential(
            nn.Linear(hidden_dim, 32),
            nn.ReLU(),
            nn.Dropout(dropout),
            nn.Linear(32, 3)
        )

    def forward(self, x):
        _, (h_n, _) = self.lstm(x)
        last_hidden  = h_n[-1]
        return self.classifier(last_hidden)


# ════════════════════════════════════════════════════════════
# 2. DATASETS
# ════════════════════════════════════════════════════════════

class StockDataset(Dataset):
    """Dataset for ValueScoringNet and ValuationClassifier."""
    def __init__(self, features, labels, label_type="score"):
        self.X = torch.tensor(features, dtype=torch.float32)
        if label_type == "score":
            self.y = torch.tensor(labels, dtype=torch.float32)
        else:
            self.y = torch.tensor(labels, dtype=torch.long)

    def __len__(self):
        return len(self.X)

    def __getitem__(self, idx):
        return self.X[idx], self.y[idx]


class SequenceDataset(Dataset):
    """Dataset for DirectionNet (LSTM)."""
    def __init__(self, sequences, labels):
        self.X = torch.tensor(sequences, dtype=torch.float32)
        self.y = torch.tensor(labels,    dtype=torch.long)

    def __len__(self):
        return len(self.X)

    def __getitem__(self, idx):
        return self.X[idx], self.y[idx]


# ════════════════════════════════════════════════════════════
# 3. LOAD FEATURES FROM DATABASE
# ════════════════════════════════════════════════════════════

def load_features_from_db():
    """Load normalized feature vectors from ann_feature_vectors table."""
    with engine.connect() as conn:
        rows = conn.execute(text("""
            SELECT s.ticker, a.features, a.feature_names
            FROM ann_feature_vectors a
            JOIN stocks s ON s.id = a.stock_id
            WHERE a.feature_version = 'v1'
            ORDER BY s.ticker
        """)).fetchall()

    if not rows:
        raise ValueError("No feature vectors found. Run feature_pipeline.py first.")

    features_list = []
    tickers       = []

    for row in rows:
        ticker   = row[0]
        features = json.loads(row[1]) if isinstance(row[1], str) else row[1]
        features_list.append(features)
        tickers.append(ticker)
        log.info(f"Loaded features for {ticker}: {len(features)} features")

    X = np.array(features_list, dtype=np.float32)
    log.info(f"Feature matrix shape: {X.shape}")
    return X, tickers


# ════════════════════════════════════════════════════════════
# 4. GENERATE LABELS
# ════════════════════════════════════════════════════════════

def generate_labels(X, tickers):
    """
    Rule-based labels from feature values for initial training.
    Replace with real historical return labels for production.
    """
    n = len(X)

    # ── Value scores (0-100) ─────────────────────────────────
    scores = np.zeros(n, dtype=np.float32)
    for i in range(n):
        f     = X[i]
        score = 50.0

        ebitda_margin = f[0]
        net_margin    = f[1]
        roe           = f[3]
        rev_growth    = f[5]
        pe            = f[10]
        d_e           = f[14]

        if ebitda_margin > 0.20: score += 10
        elif ebitda_margin > 0.10: score += 5

        if net_margin > 0.15: score += 8
        elif net_margin > 0.08: score += 4

        if roe > 0.20: score += 10
        elif roe > 0.10: score += 5

        if rev_growth > 0.15: score += 8
        elif rev_growth > 0.08: score += 4
        elif rev_growth < 0: score -= 5

        if 0 < pe < 15: score += 10
        elif pe < 25:   score += 5
        elif pe > 40:   score -= 10

        if d_e < 0.3:   score += 8
        elif d_e < 0.7: score += 4
        elif d_e > 1.5: score -= 8

        scores[i] = float(np.clip(score, 0, 100))

    # ── Valuation classes ─────────────────────────────────────
    val_classes = np.zeros(n, dtype=np.int64)
    for i, score in enumerate(scores):
        if score >= 65:   val_classes[i] = 0   # undervalued
        elif score >= 40: val_classes[i] = 1   # fairly valued
        else:             val_classes[i] = 2   # overvalued

    # ── Direction labels ──────────────────────────────────────
    dir_labels = np.zeros(n, dtype=np.int64)
    for i in range(n):
        rev_growth = X[i][5]
        ni_growth  = X[i][6]
        if rev_growth > 0.10 and ni_growth > 0:
            dir_labels[i] = 0   # UP
        elif rev_growth < -0.05 or ni_growth < -0.10:
            dir_labels[i] = 2   # DOWN
        else:
            dir_labels[i] = 1   # NEUTRAL

    log.info(f"Labels — Scores: {scores}")
    log.info(f"Labels — Valuation: {val_classes} (0=under,1=fair,2=over)")
    log.info(f"Labels — Direction: {dir_labels} (0=UP,1=NEUTRAL,2=DOWN)")

    return scores, val_classes, dir_labels


# ════════════════════════════════════════════════════════════
# 5. TRAINING
# ════════════════════════════════════════════════════════════

def train_value_scoring_net(X, scores, epochs=200):
    log.info("Training ValueScoringNet...")

    # Use full dataset as one batch (small dataset)
    dataset = StockDataset(X, scores, "score")
    loader  = DataLoader(dataset, batch_size=len(X), shuffle=True)

    model     = ValueScoringNet().to(DEVICE)
    optimizer = torch.optim.Adam(model.parameters(), lr=1e-3, weight_decay=1e-4)
    criterion = nn.MSELoss()

    best_loss = float("inf")
    for epoch in range(1, epochs + 1):
        model.train()
        total_loss = 0.0
        for X_batch, y_batch in loader:
            X_batch, y_batch = X_batch.to(DEVICE), y_batch.to(DEVICE)
            optimizer.zero_grad()
            pred = model(X_batch)
            loss = criterion(pred, y_batch)
            loss.backward()
            optimizer.step()
            total_loss += loss.item()

        avg_loss = total_loss / len(loader)
        if avg_loss < best_loss:
            best_loss = avg_loss
            torch.save(model.state_dict(), f"{MODELS_DIR}/value_scoring_net.pt")

        if epoch % 50 == 0:
            log.info(f"  [ValueScoring]  Epoch {epoch:3d} | Loss: {avg_loss:.4f}")

    log.info(f"  ValueScoringNet done. Best loss: {best_loss:.4f}")
    model.load_state_dict(torch.load(f"{MODELS_DIR}/value_scoring_net.pt", map_location=DEVICE))
    return model


def train_valuation_classifier(X, val_classes, epochs=200):
    log.info("Training ValuationClassifier...")

    dataset = StockDataset(X, val_classes, "class")
    loader  = DataLoader(dataset, batch_size=len(X), shuffle=True)

    model     = ValuationClassifier().to(DEVICE)
    optimizer = torch.optim.Adam(model.parameters(), lr=1e-3, weight_decay=1e-4)
    criterion = nn.CrossEntropyLoss()

    best_loss = float("inf")
    for epoch in range(1, epochs + 1):
        model.train()
        total_loss = 0.0
        for X_batch, y_batch in loader:
            X_batch, y_batch = X_batch.to(DEVICE), y_batch.to(DEVICE)
            optimizer.zero_grad()
            loss = criterion(model(X_batch), y_batch)
            loss.backward()
            optimizer.step()
            total_loss += loss.item()

        avg_loss = total_loss / len(loader)
        if avg_loss < best_loss:
            best_loss = avg_loss
            torch.save(model.state_dict(), f"{MODELS_DIR}/valuation_classifier.pt")

        if epoch % 50 == 0:
            log.info(f"  [Classifier]    Epoch {epoch:3d} | Loss: {avg_loss:.4f}")

    log.info(f"  ValuationClassifier done. Best loss: {best_loss:.4f}")
    model.load_state_dict(torch.load(f"{MODELS_DIR}/valuation_classifier.pt", map_location=DEVICE))
    return model


def train_direction_net(X, dir_labels, epochs=200):
    log.info("Training DirectionNet (LSTM)...")

    X_seq   = X.reshape(len(X), 1, N_FEATURES)
    dataset = SequenceDataset(X_seq, dir_labels)
    loader  = DataLoader(dataset, batch_size=len(X), shuffle=True)

    model     = DirectionNet().to(DEVICE)
    optimizer = torch.optim.Adam(model.parameters(), lr=1e-3, weight_decay=1e-4)
    criterion = nn.CrossEntropyLoss()

    best_loss = float("inf")
    for epoch in range(1, epochs + 1):
        model.train()
        total_loss = 0.0
        for X_batch, y_batch in loader:
            X_batch, y_batch = X_batch.to(DEVICE), y_batch.to(DEVICE)
            optimizer.zero_grad()
            loss = criterion(model(X_batch), y_batch)
            loss.backward()
            optimizer.step()
            total_loss += loss.item()

        avg_loss = total_loss / len(loader)
        if avg_loss < best_loss:
            best_loss = avg_loss
            torch.save(model.state_dict(), f"{MODELS_DIR}/direction_net.pt")

        if epoch % 50 == 0:
            log.info(f"  [DirectionNet]  Epoch {epoch:3d} | Loss: {avg_loss:.4f}")

    log.info(f"  DirectionNet done. Best loss: {best_loss:.4f}")
    model.load_state_dict(torch.load(f"{MODELS_DIR}/direction_net.pt", map_location=DEVICE))
    return model


# ════════════════════════════════════════════════════════════
# 6. INFERENCE
# ════════════════════════════════════════════════════════════

CLASS_LABELS     = ["undervalued", "fairly_valued", "overvalued"]
DIRECTION_LABELS = ["UP", "NEUTRAL", "DOWN"]


def load_models():
    """Load all 3 trained models."""
    value_net = ValueScoringNet().to(DEVICE)
    value_net.load_state_dict(torch.load(f"{MODELS_DIR}/value_scoring_net.pt", map_location=DEVICE))
    value_net.eval()

    classifier = ValuationClassifier().to(DEVICE)
    classifier.load_state_dict(torch.load(f"{MODELS_DIR}/valuation_classifier.pt", map_location=DEVICE))
    classifier.eval()

    direction_net = DirectionNet().to(DEVICE)
    direction_net.load_state_dict(torch.load(f"{MODELS_DIR}/direction_net.pt", map_location=DEVICE))
    direction_net.eval()

    return {"value_net": value_net, "classifier": classifier, "direction_net": direction_net}


def predict(feature_vector: np.ndarray, models: dict) -> dict:
    """Run all 3 models and return unified prediction."""
    x     = torch.tensor(feature_vector, dtype=torch.float32).unsqueeze(0).to(DEVICE)
    x_seq = x.unsqueeze(1)

    with torch.no_grad():
        score        = float(models["value_net"](x).item())
        class_logits = models["classifier"](x)
        class_probs  = F.softmax(class_logits, dim=1).squeeze().tolist()
        class_idx    = int(class_logits.argmax(dim=1).item())
        dir_logits   = models["direction_net"](x_seq)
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


def predict_ticker(ticker: str):
    """Load feature vector from DB and predict for one ticker."""
    with engine.connect() as conn:
        row = conn.execute(text("""
            SELECT a.features FROM ann_feature_vectors a
            JOIN stocks s ON s.id = a.stock_id
            WHERE s.ticker = :t AND a.feature_version = 'v1'
            ORDER BY a.as_of_date DESC LIMIT 1
        """), {"t": ticker}).fetchone()

    if not row:
        print(f"No feature vector found for {ticker}. Run feature_pipeline.py first.")
        return None

    features = json.loads(row[0]) if isinstance(row[0], str) else row[0]
    vector   = np.array(features, dtype=np.float32)
    models   = load_models()
    result   = predict(vector, models)

    print(f"\n{'='*52}")
    print(f"  ANN Prediction for {ticker}")
    print(f"{'='*52}")
    print(f"  Value Score     : {result['value_score']} / 100")
    print(f"\n  Valuation       : {result['valuation']['label'].upper()}")
    print(f"  Confidence      : {result['valuation']['confidence']*100:.1f}%")
    print(f"    Undervalued   : {result['valuation']['probabilities']['undervalued']*100:.1f}%")
    print(f"    Fairly Valued : {result['valuation']['probabilities']['fairly_valued']*100:.1f}%")
    print(f"    Overvalued    : {result['valuation']['probabilities']['overvalued']*100:.1f}%")
    print(f"\n  Direction       : {result['direction']['label']}")
    print(f"  Confidence      : {result['direction']['confidence']*100:.1f}%")
    print(f"    UP            : {result['direction']['probabilities']['UP']*100:.1f}%")
    print(f"    NEUTRAL       : {result['direction']['probabilities']['NEUTRAL']*100:.1f}%")
    print(f"    DOWN          : {result['direction']['probabilities']['DOWN']*100:.1f}%")
    print(f"{'='*52}\n")

    return result


# ════════════════════════════════════════════════════════════
# 7. ENTRY POINT
# ════════════════════════════════════════════════════════════

if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "train"

    if mode == "train":
        X, tickers = load_features_from_db()
        scores, val_classes, dir_labels = generate_labels(X, tickers)

        train_value_scoring_net(X, scores)
        train_valuation_classifier(X, val_classes)
        train_direction_net(X, dir_labels)

        print("\n✅ All 3 models trained and saved!")
        print(f"   {MODELS_DIR}/value_scoring_net.pt")
        print(f"   {MODELS_DIR}/valuation_classifier.pt")
        print(f"   {MODELS_DIR}/direction_net.pt")

        print("\n── Predictions for all stocks ──────────────")
        for ticker in tickers:
            predict_ticker(ticker)

    elif mode == "predict" and len(sys.argv) > 2:
        predict_ticker(sys.argv[2].upper())

    else:
        print("Usage:")
        print("  python ann_model.py train")
        print("  python ann_model.py predict RELIANCE")
        print("  python ann_model.py predict TCS")
        print("  python ann_model.py predict HDFCBANK")
