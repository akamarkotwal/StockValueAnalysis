"""
price_fetcher.py

Fetches live (delayed ~15 min) price data for NSE-listed Indian stocks
using Yahoo Finance via the yfinance library.

This module is intentionally separate from feature_pipeline.py — it does NOT
touch fundamentals (P/E, book value, etc.), which continue to come from the
Screener.in Excel import (Layer 1). This module is price-only.

Usage (standalone test):
    python price_fetcher.py INFY

Usage (as a module, e.g. from fastapi_server.py):
    from price_fetcher import get_live_price
    result = get_live_price("INFY")
"""

import sys
import logging
from datetime import datetime, timezone
from typing import Optional, TypedDict

import yfinance as yf

logger = logging.getLogger("price_fetcher")
logging.basicConfig(level=logging.INFO)

# NSE tickers need a ".NS" suffix for Yahoo Finance.
# BSE-only tickers would use ".BO" instead — not handled here since this
# project tracks NSE stocks per the existing handoff doc.
NSE_SUFFIX = ".NS"


class PriceResult(TypedDict):
    ticker: str
    price: Optional[float]
    currency: Optional[str]
    previous_close: Optional[float]
    change: Optional[float]
    change_percent: Optional[float]
    market_state: Optional[str]
    fetched_at: str
    status: str  # "success" | "error" | "not_found"
    message: Optional[str]


def _to_yahoo_symbol(ticker: str) -> str:
    """Convert a plain NSE ticker (e.g. 'INFY') to Yahoo Finance format ('INFY.NS')."""
    ticker = ticker.strip().upper()
    if ticker.endswith(NSE_SUFFIX) or ticker.endswith(".BO"):
        return ticker
    return f"{ticker}{NSE_SUFFIX}"


def get_live_price(ticker: str) -> PriceResult:
    """
    Fetch the latest available price for a given NSE ticker.

    Returns a PriceResult dict. Never raises — all failures are captured
    in the 'status' and 'message' fields so callers (FastAPI routes) can
    decide how to respond (e.g. 404 vs 503) without needing a try/except
    around every call site.
    """
    fetched_at = datetime.now(timezone.utc).isoformat()
    yahoo_symbol = _to_yahoo_symbol(ticker)

    try:
        stock = yf.Ticker(yahoo_symbol)

        # fast_info is much cheaper than .info (avoids a full scrape of
        # every field Yahoo exposes) and is sufficient for price/change data.
        info = stock.fast_info

        price = info.get("lastPrice")
        previous_close = info.get("previousClose")
        currency = info.get("currency")

        if price is None:
            logger.warning("No price data returned for %s", yahoo_symbol)
            return PriceResult(
                ticker=ticker.upper(),
                price=None,
                currency=None,
                previous_close=None,
                change=None,
                change_percent=None,
                market_state=None,
                fetched_at=fetched_at,
                status="not_found",
                message=f"No price data available for {yahoo_symbol}. "
                        f"Check the ticker is correct and NSE-listed.",
            )

        change = None
        change_percent = None
        if previous_close:
            change = round(price - previous_close, 2)
            change_percent = round((change / previous_close) * 100, 2)

        return PriceResult(
            ticker=ticker.upper(),
            price=round(price, 2),
            currency=currency,
            previous_close=round(previous_close, 2) if previous_close else None,
            change=change,
            change_percent=change_percent,
            market_state=info.get("marketState") if hasattr(info, "get") else None,
            fetched_at=fetched_at,
            status="success",
            message=None,
        )

    except Exception as e:
        logger.error("Error fetching price for %s: %s", yahoo_symbol, e)
        return PriceResult(
            ticker=ticker.upper(),
            price=None,
            currency=None,
            previous_close=None,
            change=None,
            change_percent=None,
            market_state=None,
            fetched_at=fetched_at,
            status="error",
            message=str(e),
        )


def get_live_prices_batch(tickers: list[str]) -> list[PriceResult]:
    """
    Fetch live prices for multiple tickers.

    Note: this currently loops and calls get_live_price() per ticker rather
    than using yfinance's multi-ticker download(), to keep error handling
    isolated per stock (one bad ticker shouldn't fail the whole batch).
    For larger batches (20+), consider switching to yf.Tickers() for fewer
    network round trips.
    """
    return [get_live_price(t) for t in tickers]


if __name__ == "__main__":
    # Quick manual test: python price_fetcher.py INFY WIPRO
    test_tickers = sys.argv[1:] if len(sys.argv) > 1 else ["INFY"]
    for t in test_tickers:
        result = get_live_price(t)
        print(result)
