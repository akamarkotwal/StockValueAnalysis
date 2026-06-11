package com.stockanalysis.repository;

import com.stockanalysis.domain.IncomeStatement;
import com.stockanalysis.domain.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface IncomeStatementRepository extends JpaRepository<IncomeStatement, Long> {

    boolean existsByStockAndPeriodTypeAndPeriodEndDate(Stock stock, String periodType, LocalDate periodEndDate);

    @Query("SELECT i FROM IncomeStatement i WHERE i.stock.id = :stockId AND i.periodType = 'Q' ORDER BY i.periodEndDate DESC LIMIT :limit")
    List<IncomeStatement> findLatestQuarters(@Param("stockId") Long stockId, @Param("limit") int limit);

    @Query("SELECT i FROM IncomeStatement i WHERE i.stock.ticker = :ticker AND i.periodType = :periodType ORDER BY i.periodEndDate DESC LIMIT 1")
    Optional<IncomeStatement> findLatestByTickerAndPeriodType(@Param("ticker") String ticker, @Param("periodType") String periodType);
}
