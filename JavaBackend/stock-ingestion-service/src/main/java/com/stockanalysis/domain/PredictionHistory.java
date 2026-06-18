package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "prediction_history")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PredictionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String ticker;

    @Column(nullable = false)
    private OffsetDateTime predictedAt;

    @Column(precision = 12, scale = 2)
    private BigDecimal priceAtPrediction;

    @Column(length = 10)
    private String predictedDirection;

    @Column(length = 20)
    private String predictedValuation;

    @Column(precision = 5, scale = 2)
    private BigDecimal valueScore;

    @Column(nullable = false)
    private OffsetDateTime evaluationDueAt;

    @Column(precision = 12, scale = 2)
    private BigDecimal priceAtEvaluation;

    @Column(length = 10)
    private String actualDirection;

    private Boolean directionCorrect;

    private OffsetDateTime evaluatedAt;

    /** PENDING → CORRECT or INCORRECT (or PRICE_UNAVAILABLE) */
    @Column(nullable = false, length = 20)
    private String status;
}
