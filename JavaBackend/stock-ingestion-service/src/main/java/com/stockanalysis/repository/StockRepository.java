package com.stockanalysis.repository;

import com.stockanalysis.domain.Stock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface StockRepository extends JpaRepository<Stock, Long> {
    Optional<Stock> findByTicker(String ticker);
    List<Stock> findByActiveTrue();

    @Query("SELECT s FROM Stock s WHERE s.sector = :sector AND s.active = true")
    List<Stock> findBySector(@Param("sector") String sector);
}
