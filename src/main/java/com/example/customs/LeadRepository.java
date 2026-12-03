package com.example.customs;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeadRepository extends JpaRepository<Lead, Long> {

    Optional<Lead> findByCompanyKey(String companyKey);

    Page<Lead> findByStatus(String status, Pageable pageable);

    List<Lead> findByStatusNot(String status);

    long countByStatus(String status);
}
