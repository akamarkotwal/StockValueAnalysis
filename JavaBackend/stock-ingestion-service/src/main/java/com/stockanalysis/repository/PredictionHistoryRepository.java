package com.stockanalysis.repository;

import com.stockanalysis.domain.PredictionHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.List;

public interface PredictionHistoryRepository extends JpaRepository<PredictionHistory, Long> {

    /** All rows for a given ticker, newest first */
    List<PredictionHistory> findByTickerOrderByPredictedAtDesc(String ticker);

    /** PENDING rows whose evaluation window has passed — fed to the scheduler */
    List<PredictionHistory> findByStatusAndEvaluationDueAtBefore(String status, OffsetDateTime cutoff);
}
