package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "income_statements",
    uniqueConstraints = @UniqueConstraint(columnNames = {"stock_id","period_type","period_end_date"}))
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class IncomeStatement {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id", nullable = false)
    private Stock stock;

    @Column(name = "period_type", length = 10)
    private String periodType;   // Q | A | TTM

    @Column(name = "period_end_date")
    private LocalDate periodEndDate;

    @Column(name = "fiscal_year")   private Integer fiscalYear;
    @Column(name = "fiscal_quarter") private Integer fiscalQuarter;

    private BigDecimal revenue;
    @Column(name = "revenue_growth_yoy") private BigDecimal revenueGrowthYoy;
    @Column(name = "gross_profit")  private BigDecimal grossProfit;
    @Column(name = "gross_margin")  private BigDecimal grossMargin;
    private BigDecimal ebitda;
    @Column(name = "ebitda_margin") private BigDecimal ebitdaMargin;
    @Column(name = "net_income")    private BigDecimal netIncome;
    @Column(name = "net_margin")    private BigDecimal netMargin;
    @Column(name = "eps_basic")     private BigDecimal epsBasic;
    @Column(name = "eps_diluted")   private BigDecimal epsDiluted;
    @Column(name = "eps_growth_yoy") private BigDecimal epsGrowthYoy;
    @Column(name = "rd_expense")    private BigDecimal rdExpense;
    @Column(name = "rd_to_revenue") private BigDecimal rdToRevenue;
    @Column(name = "sga_expense")   private BigDecimal sgaExpense;
    @Column(name = "interest_expense") private BigDecimal interestExpense;

    private String source;
    @Column(columnDefinition = "jsonb")
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    private String rawJson;
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
