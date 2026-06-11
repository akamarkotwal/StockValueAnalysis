package com.stockanalysis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.math.BigDecimal;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AlphaVantageDailyDto {
    @JsonProperty("Meta Data")           private MetaData metaData;
    @JsonProperty("Time Series (Daily)") private Map<String, DailyItem> timeSeries;

    @Data @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MetaData {
        @JsonProperty("2. Symbol")         private String symbol;
        @JsonProperty("3. Last Refreshed") private String lastRefreshed;
    }

    @Data @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DailyItem {
        @JsonProperty("1. open")   private BigDecimal open;
        @JsonProperty("2. high")   private BigDecimal high;
        @JsonProperty("3. low")    private BigDecimal low;
        @JsonProperty("4. close")  private BigDecimal close;
        @JsonProperty("5. volume") private Long volume;
    }
}
