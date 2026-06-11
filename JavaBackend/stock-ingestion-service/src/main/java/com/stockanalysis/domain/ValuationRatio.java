package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "valuation_ratios")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
@IdClass(ValuationRatioId.class)
public class ValuationRatio {

    @Id @Column(name = "time")
    private OffsetDateTime time;

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id")
    private Stock stock;

    private BigDecimal price;
    @Column(name = "market_cap")       private BigDecimal marketCap;
    @Column(name = "enterprise_value") private BigDecimal enterpriseValue;
    @Column(name = "pe_ratio")         private BigDecimal peRatio;
    @Column(name = "pb_ratio")         private BigDecimal pbRatio;
    @Column(name = "ps_ratio")         private BigDecimal psRatio;
    @Column(name = "peg_ratio")        private BigDecimal pegRatio;
    @Column(name = "ev_to_ebitda")     private BigDecimal evToEbitda;
    @Column(name = "price_to_fcf")     private BigDecimal priceToFcf;
    @Column(name = "dividend_yield")   private BigDecimal dividendYield;
    @Column(name = "earnings_yield")   private BigDecimal earningsYield;
    private BigDecimal roe;
    private BigDecimal roa;
    private BigDecimal roic;
    @Column(name = "current_ratio")    private BigDecimal currentRatio;
    @Column(name = "debt_to_equity")   private BigDecimal debtToEquity;
    @Column(name = "interest_coverage") private BigDecimal interestCoverage;
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
