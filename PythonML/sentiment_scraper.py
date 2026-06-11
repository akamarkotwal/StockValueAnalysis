import feedparser
import pandas as pd
import requests
from datetime import datetime
import time
import os

# Ticker → company name + aliases for better matching
TICKER_ALIASES = {
    "RELIANCE":   ["Reliance Industries", "Reliance", "RIL"],
    "TCS":        ["Tata Consultancy", "TCS"],
    "HDFCBANK":   ["HDFC Bank", "HDFC"],
    "INFY":       ["Infosys", "INFY"],
    "WIPRO":      ["Wipro"],
    "ICICIBANK":  ["ICICI Bank", "ICICI"],
    "HINDUNILVR": ["Hindustan Unilever", "HUL"],
    "BAJFINANCE": ["Bajaj Finance"],
    "ASIANPAINT": ["Asian Paints"],
    "MARUTI":     ["Maruti Suzuki", "Maruti"],
    "SUNPHARMA":  ["Sun Pharma", "Sun Pharmaceutical"],
    "BCG":        ["Brightcom", "BCG"],
}

def get_rss_feeds(company_name: str) -> dict:
    """Generate RSS feed URLs for a given company name."""
    query = company_name.replace(" ", "+")
    return {
        "google_news":        f"https://news.google.com/rss/search?q={query}+stock+NSE&hl=en-IN&gl=IN&ceid=IN:en",
        "google_news_market": f"https://news.google.com/rss/search?q={query}+share+price&hl=en-IN&gl=IN&ceid=IN:en",
        "moneycontrol":       "https://www.moneycontrol.com/rss/business.xml",
        "economic_times":     "https://economictimes.indiatimes.com/markets/rss.cms",
        "business_standard":  "https://www.business-standard.com/rss/markets-106.rss",
    }

def headline_matches(text: str, aliases: list[str]) -> bool:
    text_lower = text.lower()
    return any(alias.lower() in text_lower for alias in aliases)

def scrape_headlines(ticker: str, aliases: list[str] = None, max_per_feed: int = 30) -> list[dict]:
    """Public function — scrape headlines for a ticker. Used by FastAPI."""
    if aliases is None:
        aliases = TICKER_ALIASES.get(ticker.upper(), [ticker])
    
    results = []
    seen = set()
    primary = aliases[0]
    feeds = get_rss_feeds(primary)

    for source, url in feeds.items():
        try:
            feed = feedparser.parse(url)
            for entry in feed.entries[:max_per_feed]:
                title = entry.get("title", "").strip()
                summary = entry.get("summary", "")
                combined = f"{title} {summary}"

                if title in seen:
                    continue
                if not headline_matches(combined, aliases):
                    continue

                seen.add(title)
                results.append({
                    "ticker": ticker,
                    "headline": title,
                    "source": source,
                    "url": entry.get("link", ""),
                    "published": entry.get("published", str(datetime.now())),
                    "label": None
                })
            time.sleep(0.5)
        except Exception as e:
            print(f"  ⚠ Failed {source}: {e}")

    print(f"  Found {len(results)} headlines for {ticker}")
    return results

    # Use first alias as primary search term for Google News
    primary = aliases[0]
    feeds = get_rss_feeds(primary)

    for source, url in feeds.items():
        try:
            feed = feedparser.parse(url)
            for entry in feed.entries[:max_per_feed]:
                title = entry.get("title", "").strip()
                summary = entry.get("summary", "")
                combined = f"{title} {summary}"

                if title in seen:
                    continue
                if not headline_matches(combined, aliases):
                    continue

                seen.add(title)
                results.append({
                    "ticker": ticker,
                    "headline": title,
                    "source": source,
                    "url": entry.get("link", ""),
                    "published": entry.get("published", str(datetime.now())),
                    "label": None
                })
            time.sleep(0.5)
        except Exception as e:
            print(f"  ⚠ Failed {source}: {e}")

    print(f"  Found {len(results)} headlines for {ticker}")
    return results


def scrape_all(tickers: dict) -> pd.DataFrame:
    all_headlines = []
    for ticker, aliases in tickers.items():
        print(f"Scraping {ticker} ({aliases[0]})...")
        headlines = scrape_headlines(ticker, aliases)   # ← was scrape_ticker
        all_headlines.extend(headlines)

    df = pd.DataFrame(all_headlines)
    df.drop_duplicates(subset=["headline"], inplace=True)
    return df


if __name__ == "__main__":
    print("🔍 Scraping Indian stock news headlines...")
    df = scrape_all(TICKER_ALIASES)

    os.makedirs("data", exist_ok=True)
    output_path = "data/raw_headlines.csv"
    df.to_csv(output_path, index=False)

    print(f"\n✅ Saved {len(df)} unique headlines to {output_path}")
    print(f"\nPer ticker breakdown:")
    print(df.groupby("ticker")["headline"].count().sort_values(ascending=False))
    print(f"\nSample headlines:")
    print(df[["ticker", "headline"]].head(15).to_string(index=False))