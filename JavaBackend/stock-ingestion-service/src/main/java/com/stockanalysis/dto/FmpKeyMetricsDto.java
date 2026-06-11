package com.stockanalysis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.math.BigDecimal;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FmpKeyMetricsDto {
    private String date;
    private String symbol;
    private String period;
    private BigDecimal peRatio;
    private BigDecimal priceToSalesRatio;
    private BigDecimal pbRatio;
    @JsonProperty("enterpriseValueOverEBITDA") private BigDecimal evToEbitda;
    private BigDecimal priceToFreeCashFlowsRatio;
    private BigDecimal pegRatio;
    private BigDecimal dividendYield;
    private BigDecimal earningsYield;
    private BigDecimal freeCashFlowYield;
    private BigDecimal roe;
    private BigDecimal roa;
    private BigDecimal roic;
    private BigDecimal debtToEquity;
    private BigDecimal debtToAssets;
    private BigDecimal currentRatio;
    private BigDecimal interestCoverage;
    private BigDecimal bookValuePerShare;
    private BigDecimal capexToRevenue;
}
