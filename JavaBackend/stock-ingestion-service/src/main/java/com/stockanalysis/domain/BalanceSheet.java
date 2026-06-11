package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "balance_sheets",
    uniqueConstraints = @UniqueConstraint(columnNames = {"stock_id","period_type","period_end_date"}))
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class BalanceSheet {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id", nullable = false)
    private Stock stock;

    @Column(name = "period_type", length = 10) private String periodType;
    @Column(name = "period_end_date")          private LocalDate periodEndDate;
    @Column(name = "fiscal_year")              private Integer fiscalYear;
    @Column(name = "fiscal_quarter")           private Integer fiscalQuarter;

    @Column(name = "total_assets")            private BigDecimal totalAssets;
    @Column(name = "total_assets_growth_yoy") private BigDecimal totalAssetsGrowthYoy;
    @Column(name = "current_assets")          private BigDecimal currentAssets;
    @Column(name = "cash_and_equivalents")    private BigDecimal cashAndEquivalents;
    @Column(name = "total_liabilities")       private BigDecimal totalLiabilities;
    @Column(name = "current_liabilities")     private BigDecimal currentLiabilities;
    @Column(name = "long_term_debt")          private BigDecimal longTermDebt;
    @Column(name = "total_debt")              private BigDecimal totalDebt;
    @Column(name = "shareholders_equity")     private BigDecimal shareholdersEquity;
    @Column(name = "book_value_per_share")    private BigDecimal bookValuePerShare;
    private BigDecimal goodwill;
    @Column(name = "intangible_assets")       private BigDecimal intangibleAssets;
    @Column(name = "goodwill_to_assets")      private BigDecimal goodwillToAssets;
    @Column(name = "shares_outstanding")      private Long sharesOutstanding;
    @Column(name = "current_ratio")           private BigDecimal currentRatio;
    @Column(name = "quick_ratio")             private BigDecimal quickRatio;
    @Column(name = "debt_to_equity")          private BigDecimal debtToEquity;
    @Column(name = "debt_to_assets")          private BigDecimal debtToAssets;

    private String source;
    @Column(columnDefinition = "jsonb")
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    private String rawJson;
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
