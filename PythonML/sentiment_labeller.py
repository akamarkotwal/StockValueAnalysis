import pandas as pd
import os

DATA_PATH = "data/raw_headlines.csv"
LABELLED_PATH = "data/labelled_headlines.csv"

def label_headlines():
    df = pd.read_csv(DATA_PATH)
    
    # Load already-labelled if exists, resume from where we left off
    if os.path.exists(LABELLED_PATH):
        done = pd.read_csv(LABELLED_PATH)
        done_headlines = set(done["headline"].tolist())
        df = df[~df["headline"].isin(done_headlines)]
        print(f"✅ Resuming — {len(done)} already labelled, {len(df)} remaining")
    else:
        done = pd.DataFrame()
        print(f"🏷  Starting fresh — {len(df)} headlines to label")

    print("\nLabels: 1=Bullish  2=Bearish  3=Neutral  s=Skip  q=Quit\n")
    print("-" * 70)

    labelled = []
    for i, row in df.iterrows():
        print(f"\n[{row['ticker']}] {row['headline']}")
        
        while True:
            key = input("  Label (1/2/3/s/q): ").strip().lower()
            if key == "q":
                break
            elif key == "s":
                break
            elif key in ["1", "2", "3"]:
                label_map = {"1": "bullish", "2": "bearish", "3": "neutral"}
                labelled.append({
                    "ticker": row["ticker"],
                    "headline": row["headline"],
                    "source": row["source"],
                    "label": label_map[key]
                })
                break
            else:
                print("  ⚠ Invalid — enter 1, 2, 3, s, or q")
        
        if key == "q":
            print("\n👋 Saving progress and quitting...")
            break

    # Save progress
    if labelled:
        new_df = pd.DataFrame(labelled)
        combined = pd.concat([done, new_df], ignore_index=True) if len(done) > 0 else new_df
        combined.to_csv(LABELLED_PATH, index=False)
        
        counts = combined["label"].value_counts()
        print(f"\n✅ Saved! Total labelled so far: {len(combined)}")
        print(f"   Bullish:  {counts.get('bullish', 0)}")
        print(f"   Bearish:  {counts.get('bearish', 0)}")
        print(f"   Neutral:  {counts.get('neutral', 0)}")
        print(f"\nRun again to continue labelling.")
    else:
        print("Nothing new labelled.")

if __name__ == "__main__":
    label_headlines()