import pandas as pd
import numpy as np
import torch
from torch.utils.data import Dataset, DataLoader
from transformers import AutoTokenizer, AutoModelForSequenceClassification
from torch.optim import AdamW
from sklearn.model_selection import train_test_split
from sklearn.metrics import classification_report
import os

# ── Config ──────────────────────────────────────────────────────────────────
MODEL_NAME   = "ProsusAI/finbert"
DATA_PATH    = "data/labelled_headlines.csv"
MODEL_DIR    = "models/sentiment_model"
BATCH_SIZE   = 16
EPOCHS       = 5
MAX_LEN      = 128
LABEL2ID     = {"bullish": 0, "bearish": 1, "neutral": 2}
ID2LABEL     = {0: "bullish", 1: "bearish", 2: "neutral"}

# ── Dataset ──────────────────────────────────────────────────────────────────
class HeadlineDataset(Dataset):
    def __init__(self, texts, labels, tokenizer):
        self.encodings = tokenizer(
            texts, truncation=True, padding=True,
            max_length=MAX_LEN, return_tensors="pt"
        )
        self.labels = torch.tensor(labels)

    def __len__(self):
        return len(self.labels)

    def __getitem__(self, idx):
        return {
            "input_ids":      self.encodings["input_ids"][idx],
            "attention_mask": self.encodings["attention_mask"][idx],
            "labels":         self.labels[idx]
        }

# ── Train ─────────────────────────────────────────────────────────────────────
def train():
    print("📂 Loading labelled data...")
    df = pd.read_csv(DATA_PATH)
    df = df[df["label"].isin(LABEL2ID.keys())].dropna(subset=["headline"])
    
    texts  = df["headline"].tolist()
    labels = [LABEL2ID[l] for l in df["label"]]

    print(f"   Total samples: {len(texts)}")
    print(f"   Bullish: {labels.count(0)}  Bearish: {labels.count(1)}  Neutral: {labels.count(2)}")

    X_train, X_val, y_train, y_val = train_test_split(
        texts, labels, test_size=0.2, random_state=42, stratify=labels
    )
    print(f"   Train: {len(X_train)}  Val: {len(X_val)}")

    print("\n🤖 Loading FinBERT tokenizer & model...")
    tokenizer = AutoTokenizer.from_pretrained(MODEL_NAME)
    model     = AutoModelForSequenceClassification.from_pretrained(
        MODEL_NAME, num_labels=3,
        id2label=ID2LABEL, label2id=LABEL2ID,
        ignore_mismatched_sizes=True
    )

    train_dataset = HeadlineDataset(X_train, y_train, tokenizer)
    val_dataset   = HeadlineDataset(X_val,   y_val,   tokenizer)
    train_loader  = DataLoader(train_dataset, batch_size=BATCH_SIZE, shuffle=True)
    val_loader    = DataLoader(val_dataset,   batch_size=BATCH_SIZE)

    device    = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    print(f"   Device: {device}")
    model.to(device)

    optimizer = AdamW(model.parameters(), lr=2e-5, weight_decay=0.01)

    print("\n🏋️  Training...\n")
    best_val_acc = 0.0
    for epoch in range(EPOCHS):
        # ── train ──
        model.train()
        total_loss = 0
        for batch in train_loader:
            optimizer.zero_grad()
            input_ids      = batch["input_ids"].to(device)
            attention_mask = batch["attention_mask"].to(device)
            labels_batch   = batch["labels"].to(device)

            outputs = model(input_ids=input_ids, attention_mask=attention_mask, labels=labels_batch)
            loss    = outputs.loss
            loss.backward()
            optimizer.step()
            total_loss += loss.item()

        avg_loss = total_loss / len(train_loader)

        # ── validate ──
        model.eval()
        correct, total = 0, 0
        all_preds, all_true = [], []
        with torch.no_grad():
            for batch in val_loader:
                input_ids      = batch["input_ids"].to(device)
                attention_mask = batch["attention_mask"].to(device)
                labels_batch   = batch["labels"].to(device)

                outputs = model(input_ids=input_ids, attention_mask=attention_mask)
                preds   = torch.argmax(outputs.logits, dim=1)
                correct += (preds == labels_batch).sum().item()
                total   += labels_batch.size(0)
                all_preds.extend(preds.cpu().tolist())
                all_true.extend(labels_batch.cpu().tolist())

        val_acc = correct / total
        print(f"Epoch {epoch+1}/{EPOCHS}  loss={avg_loss:.4f}  val_acc={val_acc:.4f}")

        if val_acc > best_val_acc:
            best_val_acc = val_acc
            os.makedirs(MODEL_DIR, exist_ok=True)
            model.save_pretrained(MODEL_DIR)
            tokenizer.save_pretrained(MODEL_DIR)
            print(f"  💾 Best model saved (val_acc={val_acc:.4f})")

    print(f"\n✅ Training complete! Best val accuracy: {best_val_acc:.4f}")
    print("\n📊 Classification Report (last epoch):")
    print(classification_report(all_true, all_preds, target_names=["bullish", "bearish", "neutral"]))

# ── Predict ───────────────────────────────────────────────────────────────────
def predict(headlines: list[str]) -> list[dict]:
    tokenizer = AutoTokenizer.from_pretrained(MODEL_DIR)
    model     = AutoModelForSequenceClassification.from_pretrained(MODEL_DIR)
    model.eval()

    results = []
    for text in headlines:
        inputs  = tokenizer(text, return_tensors="pt", truncation=True, max_length=MAX_LEN)
        with torch.no_grad():
            outputs = model(**inputs)
        probs   = torch.softmax(outputs.logits, dim=1)[0].tolist()
        pred_id = int(torch.argmax(outputs.logits, dim=1))
        results.append({
            "headline":   text,
            "sentiment":  ID2LABEL[pred_id],
            "confidence": round(probs[pred_id], 4),
            "probabilities": {
                "bullish": round(probs[0], 4),
                "bearish": round(probs[1], 4),
                "neutral": round(probs[2], 4),
            }
        })
    return results


if __name__ == "__main__":
    import sys
    if len(sys.argv) > 1 and sys.argv[1] == "predict":
        # Quick test
        test_headlines = [
            "Reliance Industries stock rises 3% after strong Q4 results",
            "HDFC Bank shares slump 4% as NPA concerns mount",
            "TCS announces new cloud partnership with Microsoft",
        ]
        results = predict(test_headlines)
        for r in results:
            print(f"\n{r['headline']}")
            print(f"  → {r['sentiment'].upper()} ({r['confidence']*100:.1f}% confidence)")
    else:
        train()