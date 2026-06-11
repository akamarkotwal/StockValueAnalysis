package com.stockanalysis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.math.BigDecimal;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FmpCashFlowDto {
    private String date;
    private String symbol;
    private String period;
    private BigDecimal netIncome;
    private BigDecimal operatingCashFlow;
    private BigDecimal capitalExpenditure;
    private BigDecimal freeCashFlow;
    private BigDecimal dividendsPaid;
    @JsonProperty("commonStockRepurchased") private BigDecimal shareRepurchases;
    private BigDecimal netCashUsedForInvestingActivites;
    private BigDecimal netCashUsedProvidedByFinancingActivities;
}
