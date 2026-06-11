package com.stockanalysis.repository;

import com.stockanalysis.domain.Stock;
import com.stockanalysis.domain.ValuationRatio;
import com.stockanalysis.domain.ValuationRatioId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ValuationRatioRepository extends JpaRepository<ValuationRatio, ValuationRatioId> {

    void deleteByStockAndTime(Stock stock, OffsetDateTime time);

    @Query("SELECT v FROM ValuationRatio v WHERE v.stock.ticker = :ticker ORDER BY v.time DESC LIMIT 1")
    Optional<ValuationRatio> findLatestByTicker(@Param("ticker") String ticker);

    @Query("SELECT v FROM ValuationRatio v WHERE v.stock.ticker = :ticker ORDER BY v.time DESC LIMIT :limit")
    List<ValuationRatio> findHistoricalByTicker(@Param("ticker") String ticker, @Param("limit") int limit);
}
