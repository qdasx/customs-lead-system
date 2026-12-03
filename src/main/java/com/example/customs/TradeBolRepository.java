package com.example.customs;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface TradeBolRepository extends JpaRepository<TradeBol, Long>,
        JpaSpecificationExecutor<TradeBol> {

    Optional<TradeBol> findByBolNumber(String bolNumber);

    Page<TradeBol> findByCompanyKeyOrderByArrivalDateDesc(String companyKey, Pageable pageable);

    long countByCompanyKey(String companyKey);
}
