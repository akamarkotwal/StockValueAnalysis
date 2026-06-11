package com.stockanalysis.domain;

import lombok.*;
import java.io.Serializable;
import java.time.OffsetDateTime;

@Data @NoArgsConstructor @AllArgsConstructor
public class ValuationRatioId implements Serializable {
    private OffsetDateTime time;
    private Long stock;
}
