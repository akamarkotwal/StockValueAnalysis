package com.stockanalysis.repository;

import com.stockanalysis.domain.CashFlowStatement;
import com.stockanalysis.domain.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface CashFlowRepository extends JpaRepository<CashFlowStatement, Long> {

    boolean existsByStockAndPeriodTypeAndPeriodEndDate(Stock stock, String periodType, LocalDate periodEndDate);

    @Query("SELECT c FROM CashFlowStatement c WHERE c.stock.id = :stockId AND c.periodType = 'Q' ORDER BY c.periodEndDate DESC LIMIT :limit")
    List<CashFlowStatement> findLatestQuarters(@Param("stockId") Long stockId, @Param("limit") int limit);

    @Query("SELECT c FROM CashFlowStatement c WHERE c.stock.ticker = :ticker AND c.periodType = :periodType ORDER BY c.periodEndDate DESC LIMIT 1")
    Optional<CashFlowStatement> findLatestByTickerAndPeriodType(@Param("ticker") String ticker, @Param("periodType") String periodType);
}
