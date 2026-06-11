// BulkAddModal.jsx
// Save to: stock-dashboard/src/components/BulkAddModal.jsx
//
// Usage in App.jsx:
//   import BulkAddModal from './components/BulkAddModal'
//   <BulkAddModal isOpen={showBulk} onClose={() => setShowBulk(false)} onComplete={handleBulkComplete} />

import { useState, useRef } from "react";
import axios from "axios";

const API = "http://localhost:8080/api/v1";

// ── Status badge ─────────────────────────────────────────────
function StatusBadge({ status }) {
  const map = {
    registered:    { bg: "#1a3a1a", color: "#4ade80", text: "Registered" },
    already_exists:{ bg: "#2a2a1a", color: "#facc15", text: "Already exists" },
    failed:        { bg: "#3a1a1a", color: "#f87171", text: "Failed" },
    pending:       { bg: "#1a1a2a", color: "#94a3b8", text: "Pending" },
  };
  const s = map[status] || map.pending;
  return (
    <span style={{
      background: s.bg, color: s.color,
      padding: "2px 8px", borderRadius: 20,
      fontSize: 11, fontWeight: 600
    }}>{s.text}</span>
  );
}

// ── Sample CSV content ────────────────────────────────────────
const SAMPLE_CSV = `ticker,companyName,sector,exchange
WIPRO,Wipro Limited,IT,NSE
ICICIBANK,ICICI Bank,Banking,NSE
HINDUNILVR,Hindustan Unilever,FMCG,NSE
BAJFINANCE,Bajaj Finance,Finance,NSE
ASIANPAINT,Asian Paints,Consumer,NSE
MARUTI,Maruti Suzuki,Auto,NSE
SUNPHARMA,Sun Pharmaceutical,Pharma,NSE`;

// ── Preset popular NSE stocks ─────────────────────────────────
const PRESETS = [
  { ticker: "WIPRO",      companyName: "Wipro Limited",          sector: "IT" },
  { ticker: "ICICIBANK",  companyName: "ICICI Bank",             sector: "Banking" },
  { ticker: "HINDUNILVR", companyName: "Hindustan Unilever",     sector: "FMCG" },
  { ticker: "BAJFINANCE", companyName: "Bajaj Finance",          sector: "Finance" },
  { ticker: "ASIANPAINT", companyName: "Asian Paints",           sector: "Consumer" },
  { ticker: "MARUTI",     companyName: "Maruti Suzuki",          sector: "Auto" },
  { ticker: "SUNPHARMA",  companyName: "Sun Pharmaceutical",     sector: "Pharma" },
  { ticker: "AXISBANK",   companyName: "Axis Bank",              sector: "Banking" },
  { ticker: "KOTAKBANK",  companyName: "Kotak Mahindra Bank",    sector: "Banking" },
  { ticker: "NESTLEIND",  companyName: "Nestle India",           sector: "FMCG" },
  { ticker: "TITAN",      companyName: "Titan Company",          sector: "Consumer" },
  { ticker: "ULTRACEMCO", companyName: "UltraTech Cement",       sector: "Materials" },
  { ticker: "ONGC",       companyName: "Oil & Natural Gas Corp", sector: "Energy" },
  { ticker: "POWERGRID",  companyName: "Power Grid Corp",        sector: "Utilities" },
  { ticker: "DRREDDY",    companyName: "Dr Reddy's Labs",        sector: "Pharma" },
];

// ════════════════════════════════════════════════════════════
// MAIN COMPONENT
// ════════════════════════════════════════════════════════════

export default function BulkAddModal({ isOpen, onClose, onComplete }) {
  const [tab,        setTab]        = useState("paste");   // "paste" | "csv" | "preset"
  const [pasteText,  setPasteText]  = useState("");
  const [csvFile,    setCsvFile]    = useState(null);
  const [selected,   setSelected]   = useState([]);
  const [loading,    setLoading]    = useState(false);
  const [results,    setResults]    = useState(null);
  const [error,      setError]      = useState("");
  const fileRef = useRef();

  if (!isOpen) return null;

  // ── Parse paste text ────────────────────────────────────
  // Accepts: "WIPRO, INFY, TCS" or one per line
  function parsePasteEntries() {
    return pasteText
      .split(/[\n,]+/)
      .map(t => t.trim().toUpperCase())
      .filter(t => t.length > 0)
      .map(ticker => ({ ticker, companyName: ticker, sector: "Unknown", exchange: "NSE" }));
  }

  // ── Toggle preset ────────────────────────────────────────
  function togglePreset(p) {
    setSelected(prev =>
      prev.find(s => s.ticker === p.ticker)
        ? prev.filter(s => s.ticker !== p.ticker)
        : [...prev, { ...p, exchange: "NSE" }]
    );
  }

  // ── Download sample CSV ──────────────────────────────────
  function downloadSample() {
    const blob = new Blob([SAMPLE_CSV], { type: "text/csv" });
    const url  = URL.createObjectURL(blob);
    const a    = document.createElement("a");
    a.href = url; a.download = "stocks_sample.csv"; a.click();
    URL.revokeObjectURL(url);
  }

  // ── Submit ───────────────────────────────────────────────
  async function handleSubmit() {
    setLoading(true);
    setError("");
    setResults(null);

    try {
      let data;

      if (tab === "csv" && csvFile) {
        // CSV upload
        const form = new FormData();
        form.append("file", csvFile);
        const res = await axios.post(`${API}/bulk/register-csv`, form, {
          headers: { "Content-Type": "multipart/form-data" }
        });
        data = res.data;

      } else {
        // JSON register (paste or preset)
        const stocks = tab === "paste" ? parsePasteEntries() : selected;
        if (stocks.length === 0) {
          setError("Please enter at least one ticker.");
          setLoading(false);
          return;
        }
        const res = await axios.post(`${API}/bulk/register`, { stocks });
        data = res.data;
      }

      setResults(data);
      if (onComplete) onComplete(data);

    } catch (e) {
      setError(e.response?.data?.error || e.message || "Request failed");
    } finally {
      setLoading(false);
    }
  }

  // ── Reset ────────────────────────────────────────────────
  function handleClose() {
    setPasteText(""); setCsvFile(null); setSelected([]);
    setResults(null); setError(""); setLoading(false);
    onClose();
  }

  // ════════════════════════════════════════════════════════
  // RENDER
  // ════════════════════════════════════════════════════════
  return (
    <div style={{
      position: "fixed", inset: 0, background: "rgba(0,0,0,0.75)",
      display: "flex", alignItems: "center", justifyContent: "center",
      zIndex: 1000, padding: 16
    }}>
      <div style={{
        background: "#0f172a", border: "1px solid #1e293b",
        borderRadius: 16, width: "100%", maxWidth: 680,
        maxHeight: "90vh", display: "flex", flexDirection: "column",
        boxShadow: "0 25px 60px rgba(0,0,0,0.6)"
      }}>

        {/* Header */}
        <div style={{
          padding: "20px 24px", borderBottom: "1px solid #1e293b",
          display: "flex", justifyContent: "space-between", alignItems: "center"
        }}>
          <div>
            <div style={{ color: "#f1f5f9", fontSize: 18, fontWeight: 700 }}>
              Bulk Add Stocks
            </div>
            <div style={{ color: "#64748b", fontSize: 13, marginTop: 2 }}>
              Register multiple NSE/BSE stocks at once
            </div>
          </div>
          <button onClick={handleClose} style={{
            background: "none", border: "none", color: "#64748b",
            fontSize: 22, cursor: "pointer", lineHeight: 1
          }}>✕</button>
        </div>

        {/* Tabs */}
        <div style={{
          display: "flex", borderBottom: "1px solid #1e293b",
          padding: "0 24px"
        }}>
          {[
            { id: "paste",  label: "✏️  Paste Tickers" },
            { id: "csv",    label: "📄  Upload CSV" },
            { id: "preset", label: "⭐  Popular Stocks" },
          ].map(t => (
            <button key={t.id} onClick={() => setTab(t.id)} style={{
              background: "none", border: "none",
              borderBottom: tab === t.id ? "2px solid #3b82f6" : "2px solid transparent",
              color: tab === t.id ? "#3b82f6" : "#64748b",
              padding: "12px 16px", cursor: "pointer", fontSize: 13,
              fontWeight: tab === t.id ? 600 : 400, transition: "all 0.2s"
            }}>{t.label}</button>
          ))}
        </div>

        {/* Body */}
        <div style={{ flex: 1, overflowY: "auto", padding: 24 }}>

          {/* ── Results view ── */}
          {results ? (
            <div>
              {/* Summary */}
              <div style={{
                display: "grid", gridTemplateColumns: "repeat(4,1fr)",
                gap: 12, marginBottom: 20
              }}>
                {[
                  { label: "Total",      val: results.summary.total,      color: "#94a3b8" },
                  { label: "Registered", val: results.summary.registered, color: "#4ade80" },
                  { label: "Skipped",    val: results.summary.skipped,    color: "#facc15" },
                  { label: "Failed",     val: results.summary.failed,     color: "#f87171" },
                ].map(s => (
                  <div key={s.label} style={{
                    background: "#1e293b", borderRadius: 10,
                    padding: "12px 16px", textAlign: "center"
                  }}>
                    <div style={{ color: s.color, fontSize: 24, fontWeight: 700 }}>{s.val}</div>
                    <div style={{ color: "#64748b", fontSize: 12 }}>{s.label}</div>
                  </div>
                ))}
              </div>

              {/* Per-stock results */}
              <div style={{
                background: "#1e293b", borderRadius: 10, overflow: "hidden"
              }}>
                <div style={{
                  display: "grid", gridTemplateColumns: "1fr 120px 1fr",
                  padding: "8px 16px", background: "#0f172a",
                  color: "#64748b", fontSize: 12, fontWeight: 600
                }}>
                  <span>TICKER</span><span>STATUS</span><span>MESSAGE</span>
                </div>
                {results.results.map((r, i) => (
                  <div key={i} style={{
                    display: "grid", gridTemplateColumns: "1fr 120px 1fr",
                    padding: "10px 16px", borderTop: "1px solid #0f172a",
                    alignItems: "center"
                  }}>
                    <span style={{ color: "#f1f5f9", fontWeight: 600, fontFamily: "monospace" }}>
                      {r.ticker}
                    </span>
                    <StatusBadge status={r.status} />
                    <span style={{ color: "#64748b", fontSize: 12 }}>{r.message}</span>
                  </div>
                ))}
              </div>

              {results.summary.registered > 0 && (
                <div style={{
                  marginTop: 16, padding: "12px 16px",
                  background: "#1a3a1a", borderRadius: 10,
                  color: "#4ade80", fontSize: 13
                }}>
                  ✅ {results.summary.registered} stock(s) registered!
                  Now download their Excel files from Screener.in and import them
                  via the dashboard + ADD STOCK button.
                </div>
              )}
            </div>

          ) : (
            <>
              {/* ── Paste tab ── */}
              {tab === "paste" && (
                <div>
                  <div style={{ color: "#94a3b8", fontSize: 13, marginBottom: 12 }}>
                    Enter ticker symbols separated by commas or new lines:
                  </div>
                  <textarea
                    value={pasteText}
                    onChange={e => setPasteText(e.target.value)}
                    placeholder={"WIPRO, ICICIBANK, HINDUNILVR\nor one per line:\nWIPRO\nICICIBANK\nHINDUNILVR"}
                    style={{
                      width: "100%", height: 160, background: "#1e293b",
                      border: "1px solid #334155", borderRadius: 10,
                      color: "#f1f5f9", padding: 14, fontSize: 14,
                      fontFamily: "monospace", resize: "vertical",
                      boxSizing: "border-box", outline: "none"
                    }}
                  />
                  <div style={{ color: "#64748b", fontSize: 12, marginTop: 8 }}>
                    ⚠️ Company name and sector will be set to ticker name — you can update them later.
                    For full details, use the CSV option.
                  </div>
                  {pasteText && (
                    <div style={{
                      marginTop: 12, padding: "8px 14px",
                      background: "#1e293b", borderRadius: 8,
                      color: "#94a3b8", fontSize: 13
                    }}>
                      Preview: {parsePasteEntries().length} ticker(s) — {" "}
                      {parsePasteEntries().map(e => e.ticker).join(", ")}
                    </div>
                  )}
                </div>
              )}

              {/* ── CSV tab ── */}
              {tab === "csv" && (
                <div>
                  <div style={{
                    display: "flex", justifyContent: "space-between",
                    alignItems: "center", marginBottom: 12
                  }}>
                    <div style={{ color: "#94a3b8", fontSize: 13 }}>
                      Upload a CSV with columns: ticker, companyName, sector, exchange
                    </div>
                    <button onClick={downloadSample} style={{
                      background: "#1e293b", border: "1px solid #334155",
                      color: "#3b82f6", borderRadius: 8, padding: "6px 12px",
                      fontSize: 12, cursor: "pointer"
                    }}>⬇ Download sample CSV</button>
                  </div>

                  {/* CSV format example */}
                  <div style={{
                    background: "#1e293b", borderRadius: 10, padding: 14,
                    fontFamily: "monospace", fontSize: 12, color: "#64748b",
                    marginBottom: 16, lineHeight: 1.8
                  }}>
                    <div style={{ color: "#3b82f6", marginBottom: 4 }}>CSV format:</div>
                    ticker,companyName,sector,exchange<br/>
                    WIPRO,Wipro Limited,IT,NSE<br/>
                    ICICIBANK,ICICI Bank,Banking,NSE<br/>
                    BAJFINANCE,Bajaj Finance,Finance,NSE
                  </div>

                  {/* File drop zone */}
                  <div
                    onClick={() => fileRef.current?.click()}
                    style={{
                      border: `2px dashed ${csvFile ? "#3b82f6" : "#334155"}`,
                      borderRadius: 12, padding: "32px 24px", textAlign: "center",
                      cursor: "pointer", background: csvFile ? "#1a2a3a" : "#0f172a",
                      transition: "all 0.2s"
                    }}
                  >
                    {csvFile ? (
                      <div>
                        <div style={{ fontSize: 32, marginBottom: 8 }}>📄</div>
                        <div style={{ color: "#3b82f6", fontWeight: 600 }}>{csvFile.name}</div>
                        <div style={{ color: "#64748b", fontSize: 12, marginTop: 4 }}>
                          {(csvFile.size / 1024).toFixed(1)} KB — click to change
                        </div>
                      </div>
                    ) : (
                      <div>
                        <div style={{ fontSize: 36, marginBottom: 8 }}>📁</div>
                        <div style={{ color: "#94a3b8" }}>Click to select CSV file</div>
                        <div style={{ color: "#64748b", fontSize: 12, marginTop: 4 }}>
                          or drag and drop
                        </div>
                      </div>
                    )}
                  </div>
                  <input
                    ref={fileRef} type="file" accept=".csv"
                    style={{ display: "none" }}
                    onChange={e => setCsvFile(e.target.files[0])}
                  />
                </div>
              )}

              {/* ── Preset tab ── */}
              {tab === "preset" && (
                <div>
                  <div style={{
                    display: "flex", justifyContent: "space-between",
                    alignItems: "center", marginBottom: 14
                  }}>
                    <div style={{ color: "#94a3b8", fontSize: 13 }}>
                      Select from popular Nifty 50 stocks:
                    </div>
                    <div style={{ display: "flex", gap: 8 }}>
                      <button onClick={() => setSelected([...PRESETS])} style={{
                        background: "#1e293b", border: "1px solid #334155",
                        color: "#94a3b8", borderRadius: 8, padding: "5px 10px",
                        fontSize: 12, cursor: "pointer"
                      }}>Select all</button>
                      <button onClick={() => setSelected([])} style={{
                        background: "#1e293b", border: "1px solid #334155",
                        color: "#94a3b8", borderRadius: 8, padding: "5px 10px",
                        fontSize: 12, cursor: "pointer"
                      }}>Clear</button>
                    </div>
                  </div>

                  <div style={{
                    display: "grid", gridTemplateColumns: "1fr 1fr",
                    gap: 8
                  }}>
                    {PRESETS.map(p => {
                      const isSel = selected.find(s => s.ticker === p.ticker);
                      return (
                        <div key={p.ticker} onClick={() => togglePreset(p)} style={{
                          background: isSel ? "#1a2a3a" : "#1e293b",
                          border: `1px solid ${isSel ? "#3b82f6" : "#334155"}`,
                          borderRadius: 10, padding: "12px 14px", cursor: "pointer",
                          display: "flex", alignItems: "center", gap: 10,
                          transition: "all 0.15s"
                        }}>
                          <div style={{
                            width: 20, height: 20, borderRadius: 6,
                            background: isSel ? "#3b82f6" : "#0f172a",
                            border: `1px solid ${isSel ? "#3b82f6" : "#334155"}`,
                            display: "flex", alignItems: "center",
                            justifyContent: "center", flexShrink: 0, fontSize: 12
                          }}>{isSel ? "✓" : ""}</div>
                          <div style={{ flex: 1, minWidth: 0 }}>
                            <div style={{
                              color: "#f1f5f9", fontWeight: 600,
                              fontSize: 13, fontFamily: "monospace"
                            }}>{p.ticker}</div>
                            <div style={{
                              color: "#64748b", fontSize: 11,
                              whiteSpace: "nowrap", overflow: "hidden",
                              textOverflow: "ellipsis"
                            }}>{p.companyName}</div>
                          </div>
                          <span style={{
                            background: "#0f172a", color: "#64748b",
                            fontSize: 10, padding: "2px 6px", borderRadius: 20,
                            whiteSpace: "nowrap"
                          }}>{p.sector}</span>
                        </div>
                      );
                    })}
                  </div>

                  {selected.length > 0 && (
                    <div style={{
                      marginTop: 14, padding: "10px 14px",
                      background: "#1e293b", borderRadius: 8,
                      color: "#3b82f6", fontSize: 13
                    }}>
                      ✓ {selected.length} stock(s) selected: {selected.map(s => s.ticker).join(", ")}
                    </div>
                  )}
                </div>
              )}

              {error && (
                <div style={{
                  marginTop: 14, padding: "10px 14px",
                  background: "#3a1a1a", borderRadius: 8,
                  color: "#f87171", fontSize: 13
                }}>{error}</div>
              )}
            </>
          )}
        </div>

        {/* Footer */}
        <div style={{
          padding: "16px 24px", borderTop: "1px solid #1e293b",
          display: "flex", justifyContent: "flex-end", gap: 10
        }}>
          <button onClick={handleClose} style={{
            background: "#1e293b", border: "1px solid #334155",
            color: "#94a3b8", borderRadius: 10, padding: "10px 20px",
            fontSize: 14, cursor: "pointer"
          }}>
            {results ? "Close" : "Cancel"}
          </button>

          {!results && (
            <button
              onClick={handleSubmit}
              disabled={loading}
              style={{
                background: loading ? "#1e3a5f" : "#2563eb",
                border: "none", color: "#fff",
                borderRadius: 10, padding: "10px 24px",
                fontSize: 14, fontWeight: 600, cursor: loading ? "not-allowed" : "pointer",
                display: "flex", alignItems: "center", gap: 8,
                opacity: loading ? 0.7 : 1
              }}
            >
              {loading ? (
                <>
                  <span style={{
                    width: 14, height: 14, border: "2px solid #fff",
                    borderTopColor: "transparent", borderRadius: "50%",
                    display: "inline-block",
                    animation: "spin 0.8s linear infinite"
                  }}/>
                  Registering...
                </>
              ) : "Register Stocks"}
            </button>
          )}
        </div>

        <style>{`@keyframes spin { to { transform: rotate(360deg); } }`}</style>
      </div>
    </div>
  );
}
