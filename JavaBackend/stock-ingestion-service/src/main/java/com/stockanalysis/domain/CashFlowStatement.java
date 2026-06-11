package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "cash_flow_statements",
    uniqueConstraints = @UniqueConstraint(columnNames = {"stock_id","period_type","period_end_date"}))
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class CashFlowStatement {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id", nullable = false)
    private Stock stock;

    @Column(name = "period_type", length = 10) private String periodType;
    @Column(name = "period_end_date")          private LocalDate periodEndDate;

    @Column(name = "operating_cash_flow")  private BigDecimal operatingCashFlow;
    @Column(name = "capital_expenditure")  private BigDecimal capitalExpenditure;
    @Column(name = "free_cash_flow")       private BigDecimal freeCashFlow;
    @Column(name = "fcf_margin")           private BigDecimal fcfMargin;
    @Column(name = "capex_to_revenue")     private BigDecimal capexToRevenue;
    @Column(name = "dividends_paid")       private BigDecimal dividendsPaid;
    @Column(name = "share_repurchases")    private BigDecimal shareRepurchases;
    @Column(name = "investing_cash_flow")  private BigDecimal investingCashFlow;
    @Column(name = "financing_cash_flow")  private BigDecimal financingCashFlow;

    private String source;
    @Column(columnDefinition = "jsonb")
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    private String rawJson;
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
