package com.stockanalysis.repository;

import com.stockanalysis.domain.BalanceSheet;
import com.stockanalysis.domain.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface BalanceSheetRepository extends JpaRepository<BalanceSheet, Long> {

    boolean existsByStockAndPeriodTypeAndPeriodEndDate(Stock stock, String periodType, LocalDate periodEndDate);

    @Query("SELECT b FROM BalanceSheet b WHERE b.stock.id = :stockId AND b.periodType = 'Q' ORDER BY b.periodEndDate DESC LIMIT :limit")
    List<BalanceSheet> findLatestQuarters(@Param("stockId") Long stockId, @Param("limit") int limit);

    @Query("SELECT b FROM BalanceSheet b WHERE b.stock.ticker = :ticker AND b.periodType = :periodType ORDER BY b.periodEndDate DESC LIMIT 1")
    Optional<BalanceSheet> findLatestByTickerAndPeriodType(@Param("ticker") String ticker, @Param("periodType") String periodType);
}
