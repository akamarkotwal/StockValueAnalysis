import { useState, useEffect, useRef } from "react"
import axios from "axios"
import {
  BarChart, Bar, XAxis, YAxis, Tooltip,
  ResponsiveContainer, Cell
} from "recharts"
import BulkAddModal from './components/BulkAddModal'

const API = "/api/v1"

// ── Color system ─────────────────────────────────────────────
const C = {
  undervalued:   "#10d98a",
  fairly_valued: "#f5a623",
  overvalued:    "#ff4d6d",
  UP:            "#10d98a",
  NEUTRAL:       "#f5a623",
  DOWN:          "#ff4d6d",
  bullish:       "#10d98a",
  bearish:       "#ff4d6d",
  neutral:       "#f5a623",
}

// ── API helpers ──────────────────────────────────────────────
const api = {
  predict:      (t) => axios.get(`${API}/analysis/predict/${t}`).then(r => r.data),
  health:       ()  => axios.get(`${API}/analysis/health`, { timeout: 5000 }).then(r => r.data),
  sentiment:    (t) => axios.get(`${API}/analysis/sentiment/${t}`).then(r => r.data),
  price:        (t) => axios.get(`${API}/analysis/price/${t}`, { timeout: 8000 }).then(r => r.data),
  registerStock:(body) => axios.post(`${API}/stocks`, body).then(r => r.data),
  importExcel:  (ticker, file) => {
    const fd = new FormData()
    fd.append("file", file)
    return axios.post(`${API}/import/screener/${ticker}`, fd, {
      headers: { "Content-Type": "multipart/form-data" }
    }).then(r => r.data)
  },
  runPipeline: (ticker) => axios.post(`${API}/analysis/pipeline/${ticker}`, {}, {
    timeout: 120000
  }).then(r => r.data),
}

// ── Score arc SVG ────────────────────────────────────────────
function ScoreArc({ score }) {
  const color = score >= 70 ? C.undervalued : score >= 45 ? C.fairly_valued : C.overvalued
  const pct   = Math.min(score / 100, 1)
  const dash  = pct * 195
  return (
    <div style={{ position:"relative", width:110, height:62 }}>
      <svg width={110} height={62} viewBox="0 0 110 62">
        <path d="M8,58 A47,47 0 0,1 102,58" fill="none" stroke="#1e2535" strokeWidth={10} strokeLinecap="round"/>
        <path d="M8,58 A47,47 0 0,1 102,58" fill="none" stroke={color} strokeWidth={10}
              strokeLinecap="round" strokeDasharray={`${dash} 195`}
              style={{ transition:"stroke-dasharray 0.8s cubic-bezier(.4,0,.2,1)" }}/>
      </svg>
      <div style={{
        position:"absolute", bottom:0, left:0, right:0,
        textAlign:"center", fontSize:20, fontWeight:800,
        color, fontFamily:"'DM Mono', monospace", letterSpacing:-1
      }}>{score?.toFixed(1)}</div>
    </div>
  )
}

// ── Badge ────────────────────────────────────────────────────
function Badge({ label, small }) {
  const color = C[label] || "#888"
  return (
    <span style={{
      background: color + "18", color, border:`1px solid ${color}44`,
      borderRadius:4, padding: small ? "1px 7px" : "3px 10px",
      fontWeight:700, fontSize: small ? 10 : 11,
      letterSpacing:1, fontFamily:"'DM Mono', monospace"
    }}>{label?.toUpperCase().replace("_"," ")}</span>
  )
}

// ── Sentiment Bar ────────────────────────────────────────────
function SentimentBar({ sentiment }) {
  if (!sentiment || sentiment.error) return null
  const score = sentiment.sentiment_score ?? 50
  const label = sentiment.overall_sentiment
  const color = C[label] || C.neutral

  return (
    <div style={{ marginTop:10 }}>
      <div style={{ display:"flex", justifyContent:"space-between", alignItems:"center", marginBottom:4 }}>
        <span style={{ fontSize:9, color:"#2a3a5a", letterSpacing:2,
                       fontFamily:"'DM Mono', monospace" }}>SENTIMENT</span>
        <span style={{ fontSize:9, color, letterSpacing:1,
                       fontFamily:"'DM Mono', monospace", fontWeight:700 }}>
          {label?.toUpperCase()} {score.toFixed(0)}
        </span>
      </div>
      <div style={{ position:"relative", height:4, background:"#1e2535", borderRadius:2 }}>
        <div style={{
          position:"absolute", left:0, top:0, height:"100%",
          width:`${score}%`, background:color,
          borderRadius:2, transition:"width 0.8s cubic-bezier(.4,0,.2,1)",
          opacity:0.8
        }}/>
        <div style={{ position:"absolute", left:"50%", top:-1, width:1, height:6,
                      background:"#2a3a5a", transform:"translateX(-50%)" }}/>
      </div>
    </div>
  )
}

// ── Live Price Line (shared by card + detail panel) ──────────
function LivePrice({ priceData, size = "card" }) {
  if (!priceData) return (
    <div style={{
      fontSize: size === "card" ? 10 : 12,
      color:"#1e2a3a", fontFamily:"'DM Mono', monospace",
      fontStyle:"italic"
    }}>
      fetching price…
    </div>
  )
  if (priceData.error) return (
    <div style={{
      fontSize: size === "card" ? 10 : 12,
      color:"#1e2535", fontFamily:"'DM Mono', monospace"
    }}>
      price unavailable
    </div>
  )

  const change    = priceData.change ?? 0
  const changePct = priceData.change_percent ?? 0
  const color     = change >= 0 ? C.UP : C.DOWN
  const arrow     = change >= 0 ? "▲" : "▼"

  if (size === "card") {
    return (
      <div style={{ display:"flex", alignItems:"baseline", gap:6, marginBottom:10 }}>
        <span style={{
          fontSize:15, fontWeight:800, color:"#c8d8e8",
          fontFamily:"'DM Mono', monospace", letterSpacing:-0.5
        }}>
          ₹{priceData.price?.toLocaleString("en-IN", { maximumFractionDigits:2 })}
        </span>
        <span style={{
          fontSize:10, color, fontFamily:"'DM Mono', monospace", fontWeight:700
        }}>
          {arrow} {Math.abs(changePct).toFixed(2)}%
        </span>
      </div>
    )
  }

  // size === "detail"
  return (
    <div style={{
      background:"#0a0f1a", border:"1px solid #151d2e",
      borderRadius:10, padding:"10px 16px", minWidth:130
    }}>
      <div style={{ fontSize:9, color:"#2a3a5a", letterSpacing:1, marginBottom:6,
                    fontFamily:"'DM Mono', monospace" }}>LIVE PRICE</div>
      <div style={{
        fontSize:20, fontWeight:900, color:"#c8d8e8",
        fontFamily:"'DM Mono', monospace", letterSpacing:-1, marginBottom:3
      }}>
        ₹{priceData.price?.toLocaleString("en-IN", { maximumFractionDigits:2 })}
      </div>
      <div style={{ display:"flex", alignItems:"center", gap:6 }}>
        <span style={{ fontSize:11, color, fontFamily:"'DM Mono', monospace", fontWeight:700 }}>
          {arrow} {change >= 0 ? "+" : ""}{change?.toFixed(2)}
        </span>
        <span style={{ fontSize:10, color: color + "99", fontFamily:"'DM Mono', monospace" }}>
          ({changePct >= 0 ? "+" : ""}{changePct?.toFixed(2)}%)
        </span>
      </div>
      <div style={{ fontSize:9, color:"#1e2a3a", marginTop:5,
                    fontFamily:"'DM Mono', monospace" }}>
        prev close ₹{priceData.previous_close?.toLocaleString("en-IN", { maximumFractionDigits:2 })}
      </div>
    </div>
  )
}

// ── Stock card ───────────────────────────────────────────────
function StockCard({ ticker, data, sentimentData, priceData, selected, onClick, onRemove, onRefresh }) {
  const [refreshing, setRefreshing] = useState(false)
  const isLoading = !data
  const hasError  = data?.error

  async function handleRefresh(e) {
    e.stopPropagation()
    setRefreshing(true)
    await onRefresh(ticker)
    setRefreshing(false)
  }

  return (
    <div onClick={onClick} style={{
      background: selected
        ? "linear-gradient(135deg,#0d2137 0%,#0a1628 100%)"
        : "linear-gradient(135deg,#0d1117 0%,#0a0f1a 100%)",
      border:`1px solid ${selected ? "#1e4d7b" : "#151d2e"}`,
      borderRadius:14, padding:"18px 20px", cursor:"pointer",
      minWidth:200, flex:"1 1 200px", maxWidth:260,
      position:"relative", transition:"all 0.2s",
      boxShadow: selected ? "0 0 0 1px #1e4d7b44, 0 8px 32px #00000060" : "0 2px 8px #00000040"
    }}>

      {/* Top buttons — remove + refresh */}
      <div style={{ position:"absolute", top:10, right:10,
                    display:"flex", gap:4, alignItems:"center" }}>
        <button onClick={handleRefresh} title="Refresh prediction"
          style={{
            background:"transparent", border:"none",
            color: refreshing ? "#1e6fff" : "#1e2a3a",
            cursor:"pointer", fontSize:12, padding:"2px 5px",
            borderRadius:4, transition:"all 0.2s",
            animation: refreshing ? "spin 0.8s linear infinite" : "none"
          }}
          onMouseEnter={e => e.target.style.color="#1e6fff"}
          onMouseLeave={e => !refreshing && (e.target.style.color="#1e2a3a")}>
          ↻
        </button>
        <button onClick={e => { e.stopPropagation(); onRemove(ticker) }}
          style={{
            background:"transparent", border:"none", color:"#1e2a3a",
            cursor:"pointer", fontSize:13, padding:"2px 5px",
            borderRadius:4, transition:"color 0.2s"
          }}
          onMouseEnter={e => e.target.style.color="#ff4d6d"}
          onMouseLeave={e => e.target.style.color="#1e2a3a"}>✕</button>
      </div>

      <div style={{ fontSize:16, fontWeight:800, color:"#e8edf5",
                    fontFamily:"'DM Mono', monospace", marginBottom:2 }}>{ticker}</div>
      <div style={{ fontSize:10, color:"#3a4a5c", marginBottom:8, letterSpacing:1 }}>NSE INDIA</div>

      {/* Live price line — always shown when available */}
      <LivePrice priceData={priceData} size="card" />

      {(isLoading || refreshing) && (
        <div style={{ color:"#2a3a4e", fontSize:12, fontStyle:"italic" }}>
          {refreshing ? "Refreshing..." : "Loading..."}
        </div>
      )}
      {hasError && !refreshing && (
        <div style={{ color:"#ff4d6d44", fontSize:11 }}>Unavailable</div>
      )}
      {!isLoading && !hasError && !refreshing && (
        <>
          <ScoreArc score={data.value_score} />
          <div style={{ fontSize:9, color:"#2a3a5a", marginBottom:10,
                        letterSpacing:1, fontFamily:"'DM Mono', monospace" }}>VALUE SCORE / 100</div>
          <div style={{ display:"flex", gap:6, flexWrap:"wrap" }}>
            <Badge label={data.valuation?.label} small />
            <Badge label={data.direction?.label} small />
          </div>
          <SentimentBar sentiment={sentimentData} />
        </>
      )}
    </div>
  )
}

// ── Detail panel ─────────────────────────────────────────────
function DetailPanel({ ticker, data, sentiment, priceData }) {
  if (!ticker) return (
    <div style={{ color:"#1e2a3a", textAlign:"center", padding:"60px 0",
                  fontSize:14, fontStyle:"italic" }}>
      Select a stock to see deep analysis
    </div>
  )
  if (!data || data.error) return (
    <div style={{ color:"#1e2a3a", textAlign:"center", padding:"60px 0", fontSize:14 }}>
      {data?.error || "Loading analysis..."}
    </div>
  )

  const vProbs = [
    { name:"Undervalued",   value:+(data.valuation?.probabilities?.undervalued   * 100).toFixed(1), color:C.undervalued },
    { name:"Fairly Valued", value:+(data.valuation?.probabilities?.fairly_valued * 100).toFixed(1), color:C.fairly_valued },
    { name:"Overvalued",    value:+(data.valuation?.probabilities?.overvalued    * 100).toFixed(1), color:C.overvalued },
  ]
  const dProbs = [
    { name:"UP",      value:+(data.direction?.probabilities?.UP      * 100).toFixed(1), color:C.UP },
    { name:"NEUTRAL", value:+(data.direction?.probabilities?.NEUTRAL * 100).toFixed(1), color:C.NEUTRAL },
    { name:"DOWN",    value:+(data.direction?.probabilities?.DOWN    * 100).toFixed(1), color:C.DOWN },
  ]

  const tooltipStyle = {
    contentStyle:{ background:"#080d14", border:"1px solid #1a2535", borderRadius:8,
                   fontSize:12, fontFamily:"'DM Mono', monospace" },
    labelStyle:{ color:"#5a7a9a" }, itemStyle:{ color:"#e8edf5" }
  }

  return (
    <div>
      {/* Header */}
      <div style={{ display:"flex", alignItems:"flex-start",
                    justifyContent:"space-between", marginBottom:28, flexWrap:"wrap", gap:16 }}>
        <div>
          <div style={{ fontSize:28, fontWeight:900, color:"#e8edf5",
                        fontFamily:"'DM Mono', monospace", letterSpacing:-1 }}>{ticker}</div>
          <div style={{ fontSize:11, color:"#2a3a5a", letterSpacing:2, marginTop:2 }}>
            ANN DEEP ANALYSIS
          </div>
        </div>
        <div style={{ display:"flex", gap:10, alignItems:"center", flexWrap:"wrap" }}>
          <div style={{ textAlign:"center" }}>
            <ScoreArc score={data.value_score} />
            <div style={{ fontSize:9, color:"#2a3a5a", letterSpacing:1,
                          fontFamily:"'DM Mono', monospace" }}>VALUE SCORE</div>
          </div>

          {/* Live price box — sits alongside valuation/direction boxes */}
          <LivePrice priceData={priceData} size="detail" />

          <div style={{ display:"flex", flexDirection:"column", gap:8 }}>
            <div style={{ background:"#0a0f1a", border:"1px solid #151d2e",
                          borderRadius:10, padding:"10px 16px" }}>
              <div style={{ fontSize:9, color:"#2a3a5a", letterSpacing:1, marginBottom:6,
                            fontFamily:"'DM Mono', monospace" }}>VALUATION</div>
              <Badge label={data.valuation?.label} />
              <div style={{ fontSize:10, color:"#2a4060", marginTop:5,
                            fontFamily:"'DM Mono', monospace" }}>
                {(data.valuation?.confidence * 100).toFixed(2)}% confidence
              </div>
            </div>
            <div style={{ background:"#0a0f1a", border:"1px solid #151d2e",
                          borderRadius:10, padding:"10px 16px" }}>
              <div style={{ fontSize:9, color:"#2a3a5a", letterSpacing:1, marginBottom:6,
                            fontFamily:"'DM Mono', monospace" }}>DIRECTION</div>
              <Badge label={data.direction?.label} />
              <div style={{ fontSize:10, color:"#2a4060", marginTop:5,
                            fontFamily:"'DM Mono', monospace" }}>
                {(data.direction?.confidence * 100).toFixed(2)}% confidence
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Probability charts */}
      <div style={{ display:"flex", gap:20, flexWrap:"wrap" }}>
        <div style={{ flex:1, minWidth:220 }}>
          <div style={{ fontSize:10, color:"#2a3a5a", letterSpacing:2, marginBottom:12,
                        fontFamily:"'DM Mono', monospace" }}>VALUATION PROBABILITY</div>
          <ResponsiveContainer width="100%" height={160}>
            <BarChart data={vProbs} margin={{ top:4, right:8, left:-24, bottom:0 }}>
              <XAxis dataKey="name" tick={{ fill:"#2a3a5a", fontSize:10 }} axisLine={false} tickLine={false}/>
              <YAxis tick={{ fill:"#2a3a5a", fontSize:10 }} axisLine={false} tickLine={false} unit="%"/>
              <Tooltip {...tooltipStyle} formatter={v => [`${v}%`]}/>
              <Bar dataKey="value" radius={[4,4,0,0]}>
                {vProbs.map((d,i) => <Cell key={i} fill={d.color} fillOpacity={0.85}/>)}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        </div>
        <div style={{ flex:1, minWidth:220 }}>
          <div style={{ fontSize:10, color:"#2a3a5a", letterSpacing:2, marginBottom:12,
                        fontFamily:"'DM Mono', monospace" }}>DIRECTION PROBABILITY</div>
          <ResponsiveContainer width="100%" height={160}>
            <BarChart data={dProbs} margin={{ top:4, right:8, left:-24, bottom:0 }}>
              <XAxis dataKey="name" tick={{ fill:"#2a3a5a", fontSize:10 }} axisLine={false} tickLine={false}/>
              <YAxis tick={{ fill:"#2a3a5a", fontSize:10 }} axisLine={false} tickLine={false} unit="%"/>
              <Tooltip {...tooltipStyle} formatter={v => [`${v}%`]}/>
              <Bar dataKey="value" radius={[4,4,0,0]}>
                {dProbs.map((d,i) => <Cell key={i} fill={d.color} fillOpacity={0.85}/>)}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        </div>
      </div>

      {/* Sentiment section */}
      {sentiment && !sentiment.error && (
        <div style={{ marginTop:28 }}>
          <div style={{ fontSize:10, color:"#2a3a5a", letterSpacing:2, marginBottom:16,
                        fontFamily:"'DM Mono', monospace" }}>NEWS SENTIMENT</div>

          <div style={{ display:"flex", alignItems:"center", gap:16, marginBottom:16, flexWrap:"wrap" }}>
            {/* Score box */}
            <div style={{ background:"#0a0f1a", border:"1px solid #151d2e",
                          borderRadius:10, padding:"12px 20px", textAlign:"center", minWidth:80 }}>
              <div style={{
                fontSize:26, fontWeight:900, fontFamily:"'DM Mono', monospace",
                color: C[sentiment.overall_sentiment] || C.neutral
              }}>
                {sentiment.sentiment_score?.toFixed(1)}
              </div>
              <div style={{ fontSize:9, color:"#2a3a5a", letterSpacing:1,
                            fontFamily:"'DM Mono', monospace" }}>SCORE / 100</div>
            </div>

            {/* Sentiment bar + label */}
            <div style={{ flex:1, minWidth:180 }}>
              <div style={{ display:"flex", justifyContent:"space-between", marginBottom:6 }}>
                <Badge label={sentiment.overall_sentiment} />
                <span style={{ fontSize:10, color:"#2a4060", fontFamily:"'DM Mono', monospace" }}>
                  {sentiment.headlines_analysed} headlines
                </span>
              </div>
              <div style={{ position:"relative", height:6, background:"#1e2535", borderRadius:3 }}>
                <div style={{
                  position:"absolute", left:0, top:0, height:"100%",
                  width:`${sentiment.sentiment_score}%`,
                  background: C[sentiment.overall_sentiment] || C.neutral,
                  borderRadius:3, transition:"width 0.8s cubic-bezier(.4,0,.2,1)", opacity:0.85
                }}/>
                <div style={{ position:"absolute", left:"50%", top:-2, width:1, height:10,
                              background:"#2a3a5a", transform:"translateX(-50%)" }}/>
              </div>
              <div style={{ display:"flex", justifyContent:"space-between", marginTop:4 }}>
                <span style={{ fontSize:9, color:"#2a3a5a", fontFamily:"'DM Mono', monospace" }}>BEARISH</span>
                <span style={{ fontSize:9, color:"#2a3a5a", fontFamily:"'DM Mono', monospace" }}>NEUTRAL</span>
                <span style={{ fontSize:9, color:"#2a3a5a", fontFamily:"'DM Mono', monospace" }}>BULLISH</span>
              </div>
            </div>
          </div>

          {/* Headlines list */}
          <div style={{ display:"flex", flexDirection:"column", gap:8 }}>
            {(sentiment.headlines || []).slice(0, 5).map((h, i) => (
              <div key={i} style={{
                background:"#0a0f1a", border:"1px solid #0d1420",
                borderRadius:8, padding:"10px 14px",
                display:"flex", justifyContent:"space-between",
                alignItems:"flex-start", gap:12
              }}>
                <div style={{ fontSize:11, color:"#3a5a7a", lineHeight:1.6, flex:1 }}>
                  {h.headline}
                </div>
                <div style={{ flexShrink:0, display:"flex", flexDirection:"column",
                              alignItems:"flex-end", gap:4 }}>
                  <Badge label={h.sentiment} small />
                  <span style={{ fontSize:9, color:"#1e2a3a", fontFamily:"'DM Mono', monospace" }}>
                    {(h.confidence * 100).toFixed(0)}%
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Sentiment loading state */}
      {!sentiment && (
        <div style={{ marginTop:28, padding:"20px 0" }}>
          <div style={{ fontSize:10, color:"#2a3a5a", letterSpacing:2, marginBottom:12,
                        fontFamily:"'DM Mono', monospace" }}>NEWS SENTIMENT</div>
          <div style={{ fontSize:11, color:"#1e2a3a", fontStyle:"italic",
                        fontFamily:"'DM Mono', monospace" }}>
            Loading sentiment...
          </div>
        </div>
      )}
    </div>
  )
}

// ── Add Stock Modal ──────────────────────────────────────────
function AddStockModal({ onClose, onSuccess }) {
  const [step,    setStep]    = useState(1)
  const [ticker,  setTicker]  = useState("")
  const [company, setCompany] = useState("")
  const [sector,  setSector]  = useState("")
  const [file,    setFile]    = useState(null)
  const [log,     setLog]     = useState([])
  const [error,   setError]   = useState("")
  const fileRef = useRef()

  const addLog = (msg, type="info") => setLog(p => [...p, { msg, type, t: Date.now() }])
  const sectors = ["IT","Banking","Finance","Energy","FMCG","Auto","Pharma","Consumer","Telecom","Metal","Realty","Other"]

  async function handleAnalyse() {
    if (!ticker.trim() || !file) return
    setStep(3)
    setError("")
    const t = ticker.trim().toUpperCase()

    try {
      addLog(`Registering ${t}...`)
      try {
        await api.registerStock({ ticker:t, companyName:company||t, sector:sector||"Other", exchange:"NSE" })
        addLog(`✓ ${t} registered`, "success")
      } catch(regErr) {
        if (regErr.response?.status === 400) {
          addLog(`✓ ${t} already exists — continuing`, "success")
        } else {
          throw regErr
        }
      }

      addLog("Importing Screener.in data...")
      const imp = await api.importExcel(t, file)
      addLog(`✓ Imported: ${imp.annual_income} annual + ${imp.quarterly_income} quarterly records`, "success")

      addLog("Running feature pipeline...")
      await api.runPipeline(t)
      addLog("✓ Features computed", "success")

      addLog("Running ANN prediction...")
      const pred = await api.predict(t)
      addLog(`✓ Score: ${pred.value_score?.toFixed(1)} — ${pred.valuation?.label}`, "success")

      setStep(4)
      onSuccess(t, pred)
    } catch(e) {
      const msg = e.response?.data?.error || e.message || "Unknown error"
      addLog("✗ " + msg, "error")
      setError(msg)
      setStep(2)
    }
  }

  const logColor = { info:"#3a5a7a", success:"#10d98a", error:"#ff4d6d" }

  return (
    <div style={{
      position:"fixed", inset:0, background:"#000000cc",
      display:"flex", alignItems:"center", justifyContent:"center",
      zIndex:1000, backdropFilter:"blur(4px)"
    }} onClick={e => e.target===e.currentTarget && onClose()}>
      <div style={{
        background:"linear-gradient(135deg,#0a0f1a 0%,#080d14 100%)",
        border:"1px solid #1a2535", borderRadius:20,
        padding:"32px 36px", width:"100%", maxWidth:500,
        boxShadow:"0 40px 80px #000000a0"
      }}>
        <div style={{ display:"flex", justifyContent:"space-between", alignItems:"center", marginBottom:28 }}>
          <div>
            <div style={{ fontSize:20, fontWeight:900, color:"#e8edf5",
                          fontFamily:"'DM Mono', monospace" }}>Add Stock</div>
            <div style={{ fontSize:10, color:"#2a3a5a", letterSpacing:2, marginTop:2 }}>
              STEP {step} OF 4
            </div>
          </div>
          <button onClick={onClose} style={{
            background:"transparent", border:"1px solid #1a2535", color:"#3a5a7a",
            borderRadius:8, padding:"6px 12px", cursor:"pointer", fontSize:13
          }}>✕ Close</button>
        </div>

        <div style={{ background:"#0d1420", borderRadius:4, height:3, marginBottom:28 }}>
          <div style={{
            background:"linear-gradient(90deg,#1e6fff,#10d98a)",
            height:3, borderRadius:4, width:`${step * 25}%`,
            transition:"width 0.4s ease"
          }}/>
        </div>

        {(step === 1 || step === 2) && (
          <div>
            <div style={{ display:"flex", gap:12, marginBottom:14, flexWrap:"wrap" }}>
              <div style={{ flex:1, minWidth:140 }}>
                <label style={labelStyle}>NSE TICKER *</label>
                <input value={ticker} onChange={e => setTicker(e.target.value.toUpperCase())}
                  placeholder="e.g. INFY" maxLength={20} style={inputStyle} />
              </div>
              <div style={{ flex:2, minWidth:160 }}>
                <label style={labelStyle}>COMPANY NAME</label>
                <input value={company} onChange={e => setCompany(e.target.value)}
                  placeholder="e.g. Infosys Ltd" style={inputStyle} />
              </div>
            </div>
            <div style={{ marginBottom:20 }}>
              <label style={labelStyle}>SECTOR</label>
              <select value={sector} onChange={e => setSector(e.target.value)} style={inputStyle}>
                <option value="">Select sector</option>
                {sectors.map(s => <option key={s} value={s}>{s}</option>)}
              </select>
            </div>

            {ticker && (
              <div>
                <div style={{ background:"#0d1420", border:"1px solid #1a2535",
                              borderRadius:12, padding:"16px 20px", marginBottom:16 }}>
                  <div style={{ fontSize:11, color:"#2a3a5a", letterSpacing:1, marginBottom:8,
                                fontFamily:"'DM Mono', monospace" }}>STEP 1 — GET DATA FROM SCREENER.IN</div>
                  <a href={`https://www.screener.in/company/${ticker}/consolidated/`}
                     target="_blank" rel="noreferrer"
                     style={{ color:"#1e6fff", fontSize:13, textDecoration:"none",
                              display:"flex", alignItems:"center", gap:6 }}>
                    ↗ Open Screener.in page for {ticker}
                  </a>
                  <div style={{ fontSize:11, color:"#2a3a5a", marginTop:8 }}>
                    Click "Export to Excel" on that page, then upload the file below.
                  </div>
                </div>

                <div style={{ marginBottom:20 }}>
                  <div style={{ fontSize:11, color:"#2a3a5a", letterSpacing:1, marginBottom:8,
                                fontFamily:"'DM Mono', monospace" }}>STEP 2 — UPLOAD EXCEL FILE</div>
                  <div onClick={() => fileRef.current.click()} style={{
                    background: file ? "#0a1a0f" : "#0d1420",
                    border:`2px dashed ${file ? "#10d98a44" : "#1a2535"}`,
                    borderRadius:12, padding:"20px", textAlign:"center",
                    cursor:"pointer", transition:"all 0.2s"
                  }}>
                    <div style={{ fontSize:22, marginBottom:6 }}>{file ? "✓" : "📂"}</div>
                    <div style={{ fontSize:12, color: file ? "#10d98a" : "#3a5a7a" }}>
                      {file ? file.name : "Click to upload .xlsx file"}
                    </div>
                    {!file && <div style={{ fontSize:10, color:"#1e2a3a", marginTop:4 }}>
                      Screener.in export only
                    </div>}
                  </div>
                  <input ref={fileRef} type="file" accept=".xlsx"
                    style={{ display:"none" }}
                    onChange={e => setFile(e.target.files[0])} />
                </div>

                {error && (
                  <div style={{ background:"#1a0a0a", border:"1px solid #ff4d6d44",
                                borderRadius:8, padding:"10px 14px", marginBottom:16,
                                fontSize:12, color:"#ff4d6d" }}>
                    ✗ {error}
                  </div>
                )}

                <button onClick={handleAnalyse} disabled={!file} style={{
                  width:"100%", padding:"14px",
                  background: file ? "linear-gradient(135deg,#1e6fff,#0a4fd6)" : "#0d1420",
                  border:`1px solid ${file ? "#1e6fff44" : "#1a2535"}`,
                  borderRadius:10, color: file ? "#fff" : "#2a3a5a",
                  fontSize:13, fontWeight:700, cursor: file ? "pointer" : "default",
                  fontFamily:"'DM Mono', monospace", letterSpacing:1, transition:"all 0.2s"
                }}>
                  ANALYSE STOCK →
                </button>
              </div>
            )}
          </div>
        )}

        {step === 3 && (
          <div>
            <div style={{ marginBottom:16 }}>
              {log.map((l, i) => (
                <div key={i} style={{
                  fontSize:12, color:logColor[l.type], marginBottom:6,
                  fontFamily:"'DM Mono', monospace", animation:"fadeIn 0.3s ease"
                }}>
                  {l.type === "info" ? "›" : ""} {l.msg}
                </div>
              ))}
              <div style={{ display:"flex", gap:6, alignItems:"center", marginTop:10 }}>
                <div style={{ width:6, height:6, borderRadius:"50%", background:"#1e6fff",
                              animation:"pulse 1s infinite" }}/>
                <span style={{ fontSize:11, color:"#2a3a5a", fontFamily:"'DM Mono', monospace" }}>
                  Processing...
                </span>
              </div>
            </div>
          </div>
        )}

        {step === 4 && (
          <div style={{ textAlign:"center", padding:"20px 0" }}>
            <div style={{ fontSize:40, marginBottom:12 }}>✓</div>
            <div style={{ fontSize:18, fontWeight:800, color:"#10d98a",
                          fontFamily:"'DM Mono', monospace", marginBottom:8 }}>
              Analysis Complete
            </div>
            <div style={{ fontSize:12, color:"#3a5a7a", marginBottom:24 }}>
              {ticker} has been added to your dashboard
            </div>
            {log.filter(l => l.type === "success").map((l, i) => (
              <div key={i} style={{ fontSize:11, color:"#10d98a66",
                                    fontFamily:"'DM Mono', monospace", marginBottom:4 }}>
                {l.msg}
              </div>
            ))}
            <button onClick={onClose} style={{
              marginTop:20, padding:"12px 32px",
              background:"linear-gradient(135deg,#1e6fff,#0a4fd6)",
              border:"none", borderRadius:10, color:"#fff",
              fontSize:13, fontWeight:700, cursor:"pointer",
              fontFamily:"'DM Mono', monospace", letterSpacing:1
            }}>VIEW DASHBOARD →</button>
          </div>
        )}
      </div>
    </div>
  )
}

const labelStyle = {
  display:"block", fontSize:9, color:"#2a3a5a",
  letterSpacing:2, marginBottom:6,
  fontFamily:"'DM Mono', monospace"
}
const inputStyle = {
  width:"100%", background:"#0d1420", border:"1px solid #1a2535",
  borderRadius:8, padding:"10px 12px", color:"#e8edf5",
  fontSize:13, outline:"none", boxSizing:"border-box",
  fontFamily:"'DM Mono', monospace"
}

// ── Main App ─────────────────────────────────────────────────
const DEFAULTS = ["RELIANCE","TCS","HDFCBANK"]

export default function App() {
  const [tickers,     setTickers]     = useState(() => {
    try { return JSON.parse(localStorage.getItem("tickers")) || DEFAULTS }
    catch { return DEFAULTS }
  })
  const [predictions, setPredictions] = useState({})
  const [sentiments,  setSentiments]  = useState({})
  const [prices,      setPrices]      = useState({})
  const [selected,    setSelected]    = useState("RELIANCE")
  const [mlOnline,    setMlOnline]    = useState(false)
  const [showModal,   setShowModal]   = useState(false)
  const [showBulk,    setShowBulk]    = useState(false)

  useEffect(() => {
    localStorage.setItem("tickers", JSON.stringify(tickers))
  }, [tickers])

  useEffect(() => {
    const checkHealth = () => {
      axios.get(`${API}/analysis/health`, { timeout: 5000 })
        .then(r => setMlOnline(r.data?.ml_service === "online"))
        .catch(() => setMlOnline(false))
    }
    checkHealth()
    const timer = setInterval(checkHealth, 30000)
    return () => clearInterval(timer)
  }, [])

  // Load predictions for all tracked tickers
  useEffect(() => {
    tickers.forEach(t => {
      if (!predictions[t]) {
        api.predict(t)
          .then(d => setPredictions(p => ({ ...p, [t]: d })))
          .catch(() => setPredictions(p => ({ ...p, [t]: { error: true } })))
      }
    })
  }, [tickers])

  // Load live price for all tracked tickers (fire-and-forget, non-blocking)
  useEffect(() => {
    tickers.forEach(t => {
      if (!prices[t]) {
        api.price(t)
          .then(d => setPrices(p => ({ ...p, [t]: d })))
          .catch(() => setPrices(p => ({ ...p, [t]: { error: true } })))
      }
    })
  }, [tickers])

  // Load sentiment when selected stock changes
  useEffect(() => {
    if (!selected) return
    if (sentiments[selected]) return  // already loaded
    api.sentiment(selected)
      .then(d => setSentiments(p => ({ ...p, [selected]: d })))
      .catch(() => setSentiments(p => ({ ...p, [selected]: { error: true } })))
  }, [selected])

  function handleAddStock(ticker, prediction) {
    setTickers(prev => prev.includes(ticker) ? prev : [...prev, ticker])
    setPredictions(p => ({ ...p, [ticker]: prediction }))
    setSelected(ticker)
    // Fetch price for the newly added stock
    api.price(ticker)
      .then(d => setPrices(p => ({ ...p, [ticker]: d })))
      .catch(() => setPrices(p => ({ ...p, [ticker]: { error: true } })))
  }

  function handleRemove(ticker) {
    setTickers(prev => prev.filter(t => t !== ticker))
    setPredictions(p => { const n={...p}; delete n[ticker]; return n })
    setSentiments(p => { const n={...p}; delete n[ticker]; return n })
    setPrices(p => { const n={...p}; delete n[ticker]; return n })
    if (selected === ticker) setSelected(tickers.filter(t=>t!==ticker)[0] || null)
  }

  async function handleRefresh(ticker) {
    try {
      const d = await api.predict(ticker)
      setPredictions(p => ({ ...p, [ticker]: d }))
    } catch {
      setPredictions(p => ({ ...p, [ticker]: { error: true } }))
    }
  }

  return (
    <>
      <style>{`
        @import url('https://fonts.googleapis.com/css2?family=DM+Mono:wght@400;500&display=swap');
        * { margin:0; padding:0; box-sizing:border-box; }
        body { background:#060a10; }
        @keyframes pulse { 0%,100%{opacity:1} 50%{opacity:0.3} }
        @keyframes fadeIn { from{opacity:0;transform:translateY(4px)} to{opacity:1;transform:none} }
        @keyframes spin { from{transform:rotate(0deg)} to{transform:rotate(360deg)} }
        ::-webkit-scrollbar { width:4px }
        ::-webkit-scrollbar-track { background:#0a0f1a }
        ::-webkit-scrollbar-thumb { background:#1a2535; border-radius:2px }
      `}</style>

      <div style={{ minHeight:"100vh", background:"#060a10", fontFamily:"'DM Mono', monospace" }}>

        {/* Header */}
        <div style={{
          borderBottom:"1px solid #0d1420", padding:"16px 32px",
          display:"flex", justifyContent:"space-between", alignItems:"center",
          background:"#07090f"
        }}>
          <div>
            <div style={{ fontSize:16, fontWeight:500, color:"#e8edf5", letterSpacing:2 }}>
              STOCKVALUE<span style={{ color:"#1e6fff" }}>·</span>AI
            </div>
            <div style={{ fontSize:9, color:"#1a2535", letterSpacing:3, marginTop:2 }}>
              INDIAN MARKET ANALYSIS
            </div>
          </div>
          <div style={{ display:"flex", alignItems:"center", gap:16 }}>
            <div style={{ display:"flex", alignItems:"center", gap:6 }}>
              <div style={{
                width:6, height:6, borderRadius:"50%",
                background: mlOnline ? "#10d98a" : "#ff4d6d",
                boxShadow: mlOnline ? "0 0 8px #10d98a66" : "none",
                animation: mlOnline ? "pulse 2s infinite" : "none"
              }}/>
              <span style={{ fontSize:10, color: mlOnline ? "#10d98a66" : "#2a3a5a", letterSpacing:1 }}>
                ML {mlOnline ? "ONLINE" : "OFFLINE"}
              </span>
            </div>
            <button onClick={() => setShowBulk(true)} style={{
              background:"linear-gradient(135deg,#1a293a22,#1a293a11)",
              border:"1px solid #1e2a3a", borderRadius:8,
              color:"#3a5a7a", padding:"8px 16px", cursor:"pointer",
              fontSize:11, fontWeight:500, letterSpacing:1, transition:"all 0.2s"
            }}
            onMouseEnter={e => e.currentTarget.style.background="linear-gradient(135deg,#1a293a44,#1a293a22)"}
            onMouseLeave={e => e.currentTarget.style.background="linear-gradient(135deg,#1a293a22,#1a293a11)"}>
              + BULK ADD
            </button>
            <button onClick={() => setShowModal(true)} style={{
              background:"linear-gradient(135deg,#1e6fff22,#1e6fff11)",
              border:"1px solid #1e6fff44", borderRadius:8,
              color:"#1e6fff", padding:"8px 16px", cursor:"pointer",
              fontSize:11, fontWeight:500, letterSpacing:1, transition:"all 0.2s"
            }}
            onMouseEnter={e => e.currentTarget.style.background="linear-gradient(135deg,#1e6fff44,#1e6fff22)"}
            onMouseLeave={e => e.currentTarget.style.background="linear-gradient(135deg,#1e6fff22,#1e6fff11)"}>
              + ADD STOCK
            </button>
          </div>
        </div>

        <div style={{ padding:"28px 32px" }}>
          <div style={{ fontSize:9, color:"#1e2a3a", letterSpacing:3, marginBottom:16 }}>
            TRACKED STOCKS — {tickers.length}
          </div>

          {/* Stock cards */}
          <div style={{ display:"flex", gap:14, flexWrap:"wrap", marginBottom:28 }}>
            {tickers.map(t => (
              <StockCard
                key={t} ticker={t} data={predictions[t]}
                sentimentData={sentiments[t]}
                priceData={prices[t]}
                selected={selected === t}
                onClick={() => setSelected(t)}
                onRemove={handleRemove}
                onRefresh={handleRefresh}
              />
            ))}

            <div onClick={() => setShowModal(true)} style={{
              background:"transparent", border:"1px dashed #1a2535", borderRadius:14,
              padding:"18px 20px", cursor:"pointer", minWidth:160,
              flex:"1 1 160px", maxWidth:200, display:"flex", flexDirection:"column",
              alignItems:"center", justifyContent:"center",
              gap:8, transition:"all 0.2s", color:"#1e2a3a"
            }}
            onMouseEnter={e => { e.currentTarget.style.borderColor="#1e6fff44"; e.currentTarget.style.color="#1e6fff44" }}
            onMouseLeave={e => { e.currentTarget.style.borderColor="#1a2535"; e.currentTarget.style.color="#1e2a3a" }}>
              <div style={{ fontSize:24 }}>+</div>
              <div style={{ fontSize:9, letterSpacing:2 }}>ADD STOCK</div>
            </div>
          </div>

          {/* Detail panel */}
          <div style={{
            background:"linear-gradient(135deg,#080d14 0%,#060a10 100%)",
            border:"1px solid #0d1420", borderRadius:18,
            padding:"28px 32px", minHeight:320
          }}>
            <DetailPanel
              ticker={selected}
              data={predictions[selected]}
              sentiment={sentiments[selected]}
              priceData={prices[selected]}
            />
          </div>
        </div>
      </div>

      {showModal && (
        <AddStockModal
          onClose={() => setShowModal(false)}
          onSuccess={handleAddStock}
        />
      )}

      <BulkAddModal
        isOpen={showBulk}
        onClose={() => setShowBulk(false)}
        onComplete={(data) => {
          console.log("Bulk registered:", data)
          setShowBulk(false)
        }}
      />
    </>
  )
}
